package com.sviapp.turnuvafiksturu;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowInsets;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.util.Base64;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;
import java.util.concurrent.atomic.AtomicBoolean;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

// Turnuva Fikstürü Android kabuğu: public/index.html telefonun içinden açılır.
// Veriler (turnuvalar, oyuncular) cihazda localStorage'da tutulur; organizasyonlar Firebase'de. İnternet ayrıca reklam içindir:
// altta her zaman AdMob banner (alt bant) reklamı; tam ekran reklam yalnızca sayfa window.TFReklam.goster() çağırınca
// (turnuva/organizasyon kurulunca, güncellenince, kodla açılınca, PNG alınırken). Sonra sayfaya reklamBitti(1|0) bildirilir.
public class MainActivity extends Activity {
    private WebView web;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean adsStarted = new AtomicBoolean(false);
    private ConsentInformation consent;
    private InterstitialAd inter;
    private boolean interLoading;
    private FrameLayout bantKutu;   // alt bant (banner) reklam alanı
    private AdView bant;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        web = new WebView(this);
        web.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // localStorage kalıcı
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Reklam(), "TFReklam");
        web.addJavascriptInterface(new Paylas(), "TFPaylas");
        web.addJavascriptInterface(new Cikis(), "TFCikis");
        web.addJavascriptInterface(new Bildirim(), "TFBildirim");
        web.addJavascriptInterface(new Giris(), "TFGiris");
        bekleyenOrg = getIntent() == null ? null : getIntent().getStringExtra("org");
        baglanti(getIntent());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if ("file".equals(sc) || "about".equals(sc) || "data".equals(sc)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;   // dış bağlantılar tarayıcıda açılır
            }
            @Override public void onPageFinished(WebView v, String url) { orgAc(); }
        });
        // Android 15+ uygulamayı ekranın kenarına kadar çizer; durum çubuğu ve alt gezinme
        // çubuğu kadar boşluk bırakılır ki içerik onların altında kalmasın.
        // Sayfa üstte, alt bant reklam en altta (reklam yüklenene kadar yer kaplamaz).
        LinearLayout kok = new LinearLayout(this);
        kok.setOrientation(LinearLayout.VERTICAL);
        kok.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        kok.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        bantKutu = new FrameLayout(this);
        bantKutu.setBackgroundColor(getResources().getColor(R.color.bg, getTheme()));
        kok.addView(bantKutu, new LinearLayout.LayoutParams(-1, -2));
        if (android.os.Build.VERSION.SDK_INT >= 35) kok.setOnApplyWindowInsetsListener((v, ins) -> {
            int t = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime();
            android.graphics.Insets i = ins.getInsets(t);
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(kok);
        if (saved != null) web.restoreState(saved);
        else web.loadUrl("file:///android_asset/public/index.html");
        setupAds();
        geriKaydet();
    }

    // AEA/BK kullanıcıları için izin formu (UMP), ardından AdMob başlatılır
    private void setupAds() {
        consent = UserMessagingPlatform.getConsentInformation(this);
        consent.requestConsentInfoUpdate(this, new ConsentRequestParameters.Builder().build(),
            () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, err -> { if (consent.canRequestAds()) startAds(); }),
            err -> { if (consent.canRequestAds()) startAds(); });
        if (consent.canRequestAds()) startAds();
    }

    private void startAds() {
        if (!adsStarted.compareAndSet(false, true)) return;
        new Thread(() -> {
            MobileAds.initialize(this, st -> {});
            main.post(() -> { loadInter(); loadBant(); });
        }).start();
    }

    private void loadInter() {
        if (!adsStarted.get() || inter != null || interLoading) return;
        interLoading = true;
        InterstitialAd.load(this, getString(R.string.ad_interstitial), new AdRequest.Builder().build(), new InterstitialAdLoadCallback() {
            @Override public void onAdLoaded(InterstitialAd ad) { interLoading = false; inter = ad; }
            @Override public void onAdFailedToLoad(LoadAdError e) { interLoading = false; inter = null; main.postDelayed(MainActivity.this::loadInter, 30000); }
        });
    }

    // Alt bant: ekran genişliğine uyan (anchored adaptive) banner, uygulama açık olduğu sürece hep görünür
    private void loadBant() {
        if (!adsStarted.get() || bant != null || isFinishing()) return;
        String unit = getString(R.string.ad_banner);
        if (unit.isEmpty()) return;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int gen = (int) (dm.widthPixels / dm.density);
        bant = new AdView(this);
        bant.setAdUnitId(unit);
        bant.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, gen));
        bant.setAdListener(new AdListener() {
            @Override public void onAdFailedToLoad(LoadAdError e) {
                // yüklenemezse 60 sn sonra yeniden dene
                main.postDelayed(() -> { if (bant != null && !isFinishing()) bant.loadAd(new AdRequest.Builder().build()); }, 60000);
            }
        });
        bantKutu.addView(bant, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        bant.loadAd(new AdRequest.Builder().build());
    }

    @Override protected void onPause() { if (bant != null) bant.pause(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (bant != null) bant.resume(); }

    private void reklamBitti(int g) {
        if (web != null) web.evaluateJavascript("window.reklamBitti&&reklamBitti(" + g + ")", null);
    }

    private void showInterstitial() {
        final InterstitialAd ad = inter;
        if (ad == null) { loadInter(); reklamBitti(0); return; }
        inter = null;
        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override public void onAdDismissedFullScreenContent() { loadInter(); reklamBitti(1); }
            @Override public void onAdFailedToShowFullScreenContent(AdError e) { loadInter(); reklamBitti(0); }
        });
        ad.show(this);
    }

    // PNG paylaşımı: sayfa window.TFPaylas.png(base64, dosyaAdı) çağırır, Android paylaş menüsü açılır
    private class Paylas {
        // düz metin paylaşımı (turnuva kodu): window.TFPaylas.metin("...")
        @JavascriptInterface public void metin(String t) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, t == null ? "" : t);
            main.post(() -> startActivity(Intent.createChooser(i, "Paylaş")));
        }
        // panoya kopyalama: window.TFPaylas.kopyala("KOD")
        @JavascriptInterface public void kopyala(String t) {
            final String m = t == null ? "" : t;
            main.post(() -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Kod", m));
            });
        }
        @JavascriptInterface public void png(String b64, String ad) {
            try {
                byte[] veri = Base64.decode(b64, Base64.DEFAULT);
                File dir = new File(getCacheDir(), "paylas");
                dir.mkdirs();
                File[] eski = dir.listFiles();
                if (eski != null) for (File f : eski) f.delete();
                String temiz = (ad == null || ad.isEmpty()) ? "turnuva.png" : ad.replaceAll("[\\/:*?\"<>|]", "-");
                File f = new File(dir, temiz);
                try (FileOutputStream o = new FileOutputStream(f)) { o.write(veri); }
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".paylas", f);
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("image/png");
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                main.post(() -> startActivity(Intent.createChooser(i, "Paylaş")));
            } catch (Exception ignored) {}
        }
    }

    private class Reklam {
        @JavascriptInterface public void goster() { main.post(MainActivity.this::showInterstitial); }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    // Geri tuşu / geri hareketi: sayfadaki appBack() karar verir. Alt ekrandaysa bir önceki ekrana döner;
    // ana menüde "Uygulamadan çıkmak istiyor musunuz?" sorulur, Evet denirse TFCikis.cik() uygulamayı kapatır.
    // Sayfa cevap veremezse (yüklenmemiş, hata) uygulama yine tek geriyle kapanmaz: aynı soru yerel pencereyle sorulur.
    private void geri() {
        if (soruAcik) return;
        web.evaluateJavascript("(function(){try{if(window.appBack)return appBack()}catch(e){}return 'ask'})()", val -> {
            if (val == null || !val.contains("ok")) cikisSor();
        });
    }

    private boolean soruAcik;
    private void cikisSor() {
        if (soruAcik || isFinishing()) return;
        soruAcik = true;
        new android.app.AlertDialog.Builder(this)
            .setMessage("Uygulamadan çıkmak istiyor musunuz?")
            .setNegativeButton("Hayır", (d, w) -> d.dismiss())
            .setPositiveButton("Evet", (d, w) -> finish())
            .setOnDismissListener(d -> soruAcik = false)
            .show();
    }

    // ---------------- organizasyon bildirimleri (OrgKontrol) ----------------
    private String bekleyenOrg;   // bildirime dokunulunca açılacak organizasyon kodu
    private String bekleyenTur;   // bağlantıyla gelen turnuva kodu
    // turnuvafiksturu://o/KOD → organizasyon, turnuvafiksturu://t/KOD → turnuva
    private void baglanti(Intent i) {
        Uri u = i == null ? null : i.getData();
        if (u == null || !"turnuvafiksturu".equals(u.getScheme())) return;
        String kod = u.getLastPathSegment();
        if (kod == null) return;
        if ("o".equals(u.getHost())) bekleyenOrg = kod; else if ("t".equals(u.getHost())) bekleyenTur = kod;
    }
    private void orgAc() {
        if (bekleyenTur != null) {
            String k = bekleyenTur.replaceAll("[^A-Za-z0-9-]", "");
            bekleyenTur = null;
            if (!k.isEmpty()) web.evaluateJavascript("window.viewOpen&&(viewOpenScreen(),viewOpen('" + k + "'))", null);
        }
        if (bekleyenOrg == null) return;
        String id = bekleyenOrg.replaceAll("[^A-Za-z0-9]", "");
        bekleyenOrg = null;
        if (!id.isEmpty()) web.evaluateJavascript("window.orgOpen&&orgOpen('" + id + "')", null);
    }
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        bekleyenOrg = i.getStringExtra("org");
        baglanti(i);
        orgAc();
    }
    private static final String IZIN = "android.permission.POST_NOTIFICATIONS";
    private class Bildirim {
        @JavascriptInterface public void ayarla(String j) {
            OrgKontrol.ayarla(getApplicationContext(), j == null ? "{}" : j);
            if (j != null && j.contains("\"id\"")) main.post(MainActivity.this::ilkIzin);
        }
        @JavascriptInterface public void izinIste() { main.post(MainActivity.this::izinIste); }
    }
    // ilk organizasyon takibe alındığında bildirim izni bir kez sorulur (Android 13+)
    private void ilkIzin() {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        android.content.SharedPreferences p = getSharedPreferences(OrgKontrol.PREF, 0);
        if (p.getBoolean("soruldu", false) || checkSelfPermission(IZIN) == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        p.edit().putBoolean("soruldu", true).apply();
        requestPermissions(new String[]{IZIN}, 7);
    }
    // 🔔 açılınca: izin yoksa sorulur; kesin reddedildiyse bildirim ayarları açılır
    private void izinIste() {
        boolean acik = androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled();
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(IZIN) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            android.content.SharedPreferences p = getSharedPreferences(OrgKontrol.PREF, 0);
            if (!p.getBoolean("soruldu", false) || shouldShowRequestPermissionRationale(IZIN)) {
                p.edit().putBoolean("soruldu", true).apply();
                requestPermissions(new String[]{IZIN}, 7);
                return;
            }
            acik = false;
        }
        if (!acik && android.os.Build.VERSION.SDK_INT >= 26) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())); } catch (Exception ignored) {}
        }
    }

    // ---------------- Google ile giriş (Credential Manager) ----------------
    // Firebase → Authentication → Sign-in method → Google → "Web SDK yapılandırması" içindeki Web istemci kimliği.
    // Boşken uygulamada Google düğmesi görünmez.
    static final String GOOGLE_WEB_CLIENT_ID = "806039872963-kvlm76n16qr6lokd801f4acdl0jq42g1.apps.googleusercontent.com";
    private class Giris {
        @JavascriptInterface public String secenek() { return GOOGLE_WEB_CLIENT_ID.isEmpty() ? "" : "google"; }
        @JavascriptInterface public void basla(String p) { main.post(MainActivity.this::googleGiris); }
    }
    private void girisSonuc(org.json.JSONObject o) {
        main.post(() -> web.evaluateJavascript("window.girisSonuc&&girisSonuc(" + o.toString() + ")", null));
    }
    // Önce Credential Manager denenir. Bazı telefonlarda (ör. Xiaomi/HyperOS) pencere hiç açılmadan "iptal" ya da
    // yapılandırma hatası döner; o zaman klasik Google hesap seçicisine (GoogleSignIn) geçilir.
    private static final int RC_GOOGLE = 9001;
    private long googleBas, eskiBas;
    private String cmHata = "";
    private void googleGiris() {
        googleBas = android.os.SystemClock.elapsedRealtime();
        cmHata = "";
        try {
            androidx.credentials.CredentialManager cm = androidx.credentials.CredentialManager.create(this);
            com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption opt =
                new com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(GOOGLE_WEB_CLIENT_ID).build();
            androidx.credentials.GetCredentialRequest req = new androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(opt).build();
            cm.getCredentialAsync(this, req, new android.os.CancellationSignal(), androidx.core.content.ContextCompat.getMainExecutor(this),
                new androidx.credentials.CredentialManagerCallback<androidx.credentials.GetCredentialResponse, androidx.credentials.exceptions.GetCredentialException>() {
                    @Override public void onResult(androidx.credentials.GetCredentialResponse r) {
                        try {
                            androidx.credentials.Credential c = r.getCredential();
                            if (c instanceof androidx.credentials.CustomCredential && com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) {
                                String tok = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(c.getData()).getIdToken();
                                girisSonuc(new org.json.JSONObject().put("p", "google.com").put("tok", tok));
                            } else googleEski();
                        } catch (Exception e) { googleEski(); }
                    }
                    @Override public void onError(androidx.credentials.exceptions.GetCredentialException e) {
                        cmHata = e.getClass().getSimpleName().replace("GetCredential", "").replace("Exception", "") + (e.getMessage() == null ? "" : ": " + e.getMessage());
                        boolean hizli = android.os.SystemClock.elapsedRealtime() - googleBas < 2500;
                        // gerçekten kullanıcı kapattıysa sessizce dur; pencere hiç görünmeden döndüyse klasik seçiciye geç
                        if (e instanceof androidx.credentials.exceptions.GetCredentialCancellationException && !hizli) {
                            try { girisSonuc(new org.json.JSONObject().put("iptal", 1)); } catch (Exception ignored) {}
                        } else googleEski();
                    }
                });
        } catch (Exception e) {
            googleEski();
        }
    }
    private void googleEski() {
        try {
            com.google.android.gms.auth.api.signin.GoogleSignInOptions gso =
                new com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(GOOGLE_WEB_CLIENT_ID).requestEmail().build();
            com.google.android.gms.auth.api.signin.GoogleSignInClient c = com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, gso);
            // her seferinde hesap seçtirmek için önceki oturum kapatılır
            c.signOut().addOnCompleteListener(t -> {
                try { eskiBas = android.os.SystemClock.elapsedRealtime(); startActivityForResult(c.getSignInIntent(), RC_GOOGLE); }
                catch (Exception e) { googleHata("Google girişi başlatılamadı."); }
            });
        } catch (Exception e) {
            googleHata("Google girişi başlatılamadı.");
        }
    }
    private void googleHata(String m) {
        String t = m + " [Teşhis: imza " + imzalar() + (cmHata.isEmpty() ? "" : " · CM " + cmHata) + "]";
        try { girisSonuc(new org.json.JSONObject().put("err", t)); } catch (Exception ignored) {}
    }
    // Telefonun bu uygulamada gördüğü imza anahtarlarının SHA-1'i (ilk 4 bayt). Google girişi bunu Firebase'deki SHA-1'lerle karşılaştırır.
    private String imzalar() {
        try {
            android.content.pm.Signature[] ss;
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                android.content.pm.SigningInfo si = getPackageManager().getPackageInfo(getPackageName(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES).signingInfo;
                ss = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
            } else {
                ss = getPackageManager().getPackageInfo(getPackageName(), android.content.pm.PackageManager.GET_SIGNATURES).signatures;
            }
            StringBuilder sb = new StringBuilder();
            for (android.content.pm.Signature g : ss) {
                byte[] d = java.security.MessageDigest.getInstance("SHA-1").digest(g.toByteArray());
                if (sb.length() > 0) sb.append(", ");
                for (int i = 0; i < 4; i++) { if (i > 0) sb.append(':'); sb.append(String.format("%02X", d[i])); }
            }
            return sb.toString();
        } catch (Exception e) { return "?"; }
    }
    @Override
    protected void onActivityResult(int rq, int rs, Intent d) {
        super.onActivityResult(rq, rs, d);
        if (rq != RC_GOOGLE) return;
        try {
            com.google.android.gms.auth.api.signin.GoogleSignInAccount a =
                com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(d).getResult(com.google.android.gms.common.api.ApiException.class);
            String tok = a == null ? null : a.getIdToken();
            if (tok == null || tok.isEmpty()) { googleHata("Google girişi tamamlanamadı."); return; }
            girisSonuc(new org.json.JSONObject().put("p", "google.com").put("tok", tok));
        } catch (com.google.android.gms.common.api.ApiException e) {
            int k = e.getStatusCode();
            boolean hizli = android.os.SystemClock.elapsedRealtime() - eskiBas < 2500;
            if ((k == 12501 || k == 16) && hizli) googleHata("Google hesap penceresi açılamadı (kod " + k + ").");
            else if (k == 12501 || k == 16) { try { girisSonuc(new org.json.JSONObject().put("iptal", 1)); } catch (Exception ignored) {} }
            else if (k == 7) googleHata("İnternet bağlantısı yok; tekrar dene.");
            else if (k == 10) googleHata("Google girişi bu sürümde ayarlı değil (kod 10). Geliştiriciye bildir.");
            else googleHata("Google girişi yapılamadı (kod " + k + ").");
        } catch (Exception e) {
            googleHata("Google girişi tamamlanamadı.");
        }
    }

    private class Cikis {
        @JavascriptInterface public void cik() { main.post(MainActivity.this::finish); }
    }

    // Android 13+ (hedef API 36): geri hareketi onBackPressed'i çağırmaz, bu yüzden geri çağrısı kaydedilir
    private android.window.OnBackInvokedCallback geriCagri;
    private void geriKaydet() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            geriCagri = this::geri;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, geriCagri);
        }
    }

    @Override
    protected void onDestroy() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && geriCagri != null) getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(geriCagri);
        if (bant != null) bant.destroy();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { geri(); }
}
