import UIKit
import AuthenticationServices
import CryptoKit

// =====================================================================
// Apple ve Google ile giriş (iPhone)
// Apple: iPhone'un kendi "Apple ile giriş" penceresi. Google: Google'ın giriş sayfası Apple'ın güvenli giriş penceresinde
// (ASWebAuthenticationSession) açılır; uygulama içi web görünümünde Google girişine izin verilmez.
// Sonuç sayfaya window.girisSonuc({p, tok, nonce?, kod?}) ile verilir; Firebase girişini sayfa yapar (org.js → idpFirebase).
// =====================================================================
final class Giris: NSObject, ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding,
                   ASWebAuthenticationPresentationContextProviding {
  // Firebase → Proje ayarları → iOS uygulaması → GoogleService-Info.plist içindeki CLIENT_ID
  // (…apps.googleusercontent.com). Boşken iPhone'da yalnızca Apple düğmesi görünür.
  static let googleIOSClientID = "806039872963-ot2n22r9di35jgdcatj4n9klbvp8k07j.apps.googleusercontent.com"
  static var secenekler: String { googleIOSClientID.isEmpty ? "apple" : "apple,google" }

  private weak var vc: UIViewController?
  private let sonuc: ([String: Any]) -> Void
  private var hamNonce = ""
  private var oturum: ASWebAuthenticationSession?

  init(vc: UIViewController, sonuc: @escaping ([String: Any]) -> Void) {
    self.vc = vc
    self.sonuc = sonuc
  }

  private func bitir(_ o: [String: Any]) { DispatchQueue.main.async { self.sonuc(o) } }

  private static func rastgele(_ n: Int = 32) -> String {
    let h = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-._")
    return String((0..<n).map { _ in h.randomElement()! })
  }

  // ---------------- Apple ----------------
  func apple() {
    hamNonce = Self.rastgele()
    let r = ASAuthorizationAppleIDProvider().createRequest()
    r.requestedScopes = [.email, .fullName]
    r.nonce = SHA256.hash(data: Data(hamNonce.utf8)).map { String(format: "%02x", $0) }.joined()
    let c = ASAuthorizationController(authorizationRequests: [r])
    c.delegate = self
    c.presentationContextProvider = self
    c.performRequests()
  }

  func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
    guard let k = authorization.credential as? ASAuthorizationAppleIDCredential,
          let t = k.identityToken, let tok = String(data: t, encoding: .utf8) else {
      bitir(["err": "Apple girişi tamamlanamadı."]); return
    }
    var o: [String: Any] = ["p": "apple.com", "tok": tok, "nonce": hamNonce]
    if let c = k.authorizationCode, let s = String(data: c, encoding: .utf8) { o["kod"] = s }
    bitir(o)
  }

  func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
    let iptal = (error as? ASAuthorizationError)?.code == .canceled
    bitir(iptal ? ["iptal": 1] : ["err": "Apple girişi yapılamadı."])
  }

  func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
    return vc?.view.window ?? UIWindow()
  }
  func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
    return vc?.view.window ?? UIWindow()
  }

  // ---------------- Google (OAuth, PKCE) ----------------
  func google() {
    let id = Self.googleIOSClientID
    guard !id.isEmpty else { bitir(["err": "Google girişi henüz hazır değil."]); return }
    let sema = id.components(separatedBy: ".").reversed().joined(separator: ".")   // com.googleusercontent.apps.XXX
    let donus = sema + ":/oauth2redirect"
    let dogrulayici = Self.rastgele(64)
    let meydan = Data(SHA256.hash(data: Data(dogrulayici.utf8))).base64EncodedString()
      .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    var u = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")!
    u.queryItems = [
      URLQueryItem(name: "client_id", value: id),
      URLQueryItem(name: "redirect_uri", value: donus),
      URLQueryItem(name: "response_type", value: "code"),
      URLQueryItem(name: "scope", value: "openid email profile"),
      URLQueryItem(name: "code_challenge", value: meydan),
      URLQueryItem(name: "code_challenge_method", value: "S256"),
      URLQueryItem(name: "prompt", value: "select_account"),
    ]
    guard let adres = u.url else { bitir(["err": "Google girişi başlatılamadı."]); return }
    let s = ASWebAuthenticationSession(url: adres, callbackURLScheme: sema) { [weak self] url, err in
      guard let self = self else { return }
      guard let url = url,
            let kod = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "code" })?.value else {
        let iptal = (err as? ASWebAuthenticationSessionError)?.code == .canceledLogin
        self.bitir(iptal ? ["iptal": 1] : ["err": "Google girişi yapılamadı."]); return
      }
      self.kodDegistir(kod, id: id, donus: donus, dogrulayici: dogrulayici)
    }
    s.presentationContextProvider = self
    oturum = s
    if !s.start() { bitir(["err": "Google girişi başlatılamadı."]) }
  }

  private func kodDegistir(_ kod: String, id: String, donus: String, dogrulayici: String) {
    var r = URLRequest(url: URL(string: "https://oauth2.googleapis.com/token")!, timeoutInterval: 20)
    r.httpMethod = "POST"
    r.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
    func k(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s }
    r.httpBody = "grant_type=authorization_code&code=\(k(kod))&client_id=\(k(id))&redirect_uri=\(k(donus))&code_verifier=\(k(dogrulayici))".data(using: .utf8)
    URLSession.shared.dataTask(with: r) { [weak self] data, _, _ in
      guard let self = self else { return }
      guard let data = data, let o = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
            let tok = o["id_token"] as? String else { self.bitir(["err": "Google girişi tamamlanamadı."]); return }
      self.bitir(["p": "google.com", "tok": tok])
    }.resume()
  }
}
