// =====================================================================
// Üyelik ve yedekleme
// Üye = mail, Google ya da Apple ile giriş yapmış kişi (anonim kimlik üye sayılmaz).
// Yeni organizasyon kurmak ve PNG almak üyelik ister. Üyeler bütün bilgilerini (turnuvalar, listeler,
// organizasyon listesi; localStorage "tf2" = DB) Firestore'a yedekler: yedek/{uid} (özet) + yedek/{uid}/p/{i} (parçalar).
// Otomatik yedek yalnızca bu telefon o hesabın yedeğiyle eşleştirildiyse (DB.yk === uid) çalışır; böylece yeni bir
// telefonda giriş yapılınca boş telefon, buluttaki yedeğin üzerine yazmaz.
// =====================================================================
function uye(){var a=myAuth();return!!(a&&a.rt&&(a.em||a.pv))}
function uyeAd(){var a=myAuth()||{};return a.em||(a.pv==="apple.com"?"Apple hesabı":a.pv==="google.com"?"Google hesabı":"")}
// Tek düğme: Giriş yap / Üye ol (aynı sayfa; Google/Apple ikisini birden yapar, mailde sayfadaki seçici) — üyeyse Hesabım
function uyeDugmeleri(){
  if(uye())return'<button class="big alt" onclick="hesapAc()"><span class="ic">👤</span><span>Hesabım<small>'+esc(uyeAd())+(DB.yt?" · Son yedek: "+yedekZaman(DB.yt):"")+"</small></span></button>";
  return'<button class="big alt" onclick="girisAc(\'in\')"><span class="ic">👤</span><span>Giriş yap / Üye ol<small>Hesabın yoksa aynı yerden üye olursun</small></span></button>'}
function yedekZaman(t){try{return new Date(t).toLocaleString("tr-TR",{day:"numeric",month:"short",hour:"2-digit",minute:"2-digit"})}catch(e){return""}}
// bulunduğun ekrana geri dönülebilsin diye önceki ekran saklanır
function girisAc(m,msg){var once=V.v==="hesap"||V.v==="orgmail"?V.once:V;V={v:"orgmail",mm:m||"in",em:"",once:once,mesaj:msg||""};window.scrollTo(0,0);render()}
function hesapAc(msg){var once=V.v==="hesap"||V.v==="orgmail"?V.once:V;V={v:"hesap",once:once,mesaj:msg||""};window.scrollTo(0,0);render()}
function oncekine(){var o=V.once;if(o&&o.v){V=o;render()}else go("menu")}
// üyelik isteyen işlemler bunu çağırır; üye değilse hesap ekranına yönlendirir
function uyeIste(msg){if(uye())return true;hesapAc(msg||"Bu özellik için üye ol ya da giriş yap.");return false}

function hesapV(){var h=head(uye()?"Hesabım":"Üyelik","oncekine()");
  if(V.mesaj)h+='<div class="card" style="text-align:left">'+esc(V.mesaj)+"</div>";
  if(!uye())return h+uyeDugmeleri();
  var a=myAuth();
  h+='<div class="card"><div style="text-align:left;word-break:break-all">👤 <b>'+esc(uyeAd())+"</b>"+(a.pv?' <span class="tg">'+(a.pv==="apple.com"?"Apple":"Google")+"</span>":"")+"</div></div>";
  // yeni telefonda: buluttaki yedek bulundu
  if(V.bulut&&DB.yk!==a.uid){var b=V.bulut;
    h+='<div class="card" style="text-align:left"><b>Hesabında yedek var</b><div class="mu" style="text-align:left">'+yedekZaman(b.t)+(b.tn!=null?" · "+b.tn+" turnuva":"")+(b.cihaz?" · "+esc(b.cihaz):"")+'</div>'
      +'<button style="width:100%;margin-top:8px" '+(V.busy?"disabled":"")+' onclick="yedekYukle()">📥 Bu telefona yükle</button>'
      +'<div class="mu" style="text-align:left">Bu telefondaki bilgiler silinmez; yedektekilerle birleştirilir.</div></div>'}
  h+='<div class="card"><div class="lbl" style="margin-top:0">Yedek</div>';
  h+='<div class="mu" style="text-align:left">'+(DB.yt?"Son yedek: "+yedekZaman(DB.yt):"Bu telefondan henüz yedek alınmadı.")+"</div>";
  h+='<button style="width:100%;margin-top:8px" '+(V.busy?"disabled":"")+' onclick="yedekle()">☁️ Şimdi yedekle</button>';
  h+='<button class="g" style="width:100%;margin-top:8px" '+(V.busy?"disabled":"")+' onclick="yedekBak(1)">📥 Yedeği bu telefona yükle</button>';
  h+='<div class="lbl">Otomatik yedekleme</div><div class="seg"><button class="'+(DB.oyk!==false?"on":"")+'" onclick="DB.oyk=true;store();render()">Açık</button><button class="'+(DB.oyk===false?"on":"")+'" onclick="DB.oyk=false;store();render()">Kapalı</button></div>';
  if(V.busy)h+='<div class="mu">'+esc(V.busy)+"</div>";
  if(V.err)h+='<div class="mu" style="color:var(--rd);text-align:left">'+esc(V.err)+"</div>";
  if(V.inf)h+='<div class="mu" style="text-align:left">'+esc(V.inf)+"</div>";
  h+="</div>";
  h+='<div class="card"><div class="btns" style="margin:0"><button class="'+(V.mo?"w":"g")+'" onclick="mailOut()">'+(V.mo?"Çıkılsın mı?":"Çıkış yap")+'</button><button class="d" onclick="V={v:\'orgmail\',mm:\'del\',em:uyeAd(),once:V.once};render()">Hesabı sil</button></div></div>';
  return h}

// ---------------- yedekle / yükle ----------------
var YP=300000;   // parça boyu (karakter); Firestore belge sınırının (1 MB) altında kalır
function yedekVeri(){var c={};for(var k in DB)if(k!=="yk"&&k!=="yt"&&k!=="oyk")c[k]=DB[k];return JSON.stringify(c)}
function yedekle(sessiz){if(!uye())return Promise.resolve();
  if(!sessiz){V.busy="Yedekleniyor…";V.err="";V.inf="";render()}
  var j=yedekVeri(),n=Math.max(1,Math.ceil(j.length/YP)),uid,eski=0;
  return auth().then(function(a){uid=a.uid;return api("GET","/yedek/"+uid).then(function(d){eski=+fr(d.fields).n||0},function(){})})
    .then(function(){var w=[],t=Date.now();
      for(var i=0;i<n;i++)w.push({update:{name:DNAME("/yedek/"+uid+"/p/"+i),fields:fv({s:j.slice(i*YP,(i+1)*YP)})}});
      for(i=n;i<eski;i++)w.push({delete:DNAME("/yedek/"+uid+"/p/"+i)});
      w.push({update:{name:DNAME("/yedek/"+uid),fields:fv({t:t,n:n,tn:Object.keys(DB.tours||{}).length,cihaz:cihazAdi()})}});
      return api("POST",":commit",{writes:w}).then(function(){DB.yt=t;DB.yk=uid;yStore()})})
    .then(function(){if(!sessiz){V.busy="";V.inf="Yedeklendi.";render()}},
      function(e){if(!sessiz){V.busy="";V.err="Yedeklenemedi: "+errTx(e);render()}})}
function cihazAdi(){var u=navigator.userAgent;return/iPhone/.test(u)?"iPhone":/iPad/.test(u)?"iPad":/Android/.test(u)?"Android":"Tarayıcı"}
// buluttaki yedeğin özetine bakar; yukle=1 ise doğrudan yükler
function yedekBak(yukle){V.busy="Yedek aranıyor…";V.err="";V.inf="";render();
  return auth().then(function(a){return api("GET","/yedek/"+a.uid)}).then(function(d){V.bulut=fr(d.fields);V.busy="";if(yukle)return yedekYukle();render()},
    function(e){V.busy="";V.err=e&&e.st===404?"Hesabında henüz yedek yok.":"Yedeğe ulaşılamadı: "+errTx(e);render()})}
function yedekYukle(){var b=V.bulut;if(!b)return yedekBak(1);V.busy="Yükleniyor…";V.err="";render();var uid;
  return auth().then(function(a){uid=a.uid;var L=[];for(var i=0;i<(+b.n||0);i++)L.push(api("GET","/yedek/"+uid+"/p/"+i));return Promise.all(L)})
    .then(function(ps){var j=ps.map(function(d){return fr(d.fields).s||""}).join("");yedekBirlestir(JSON.parse(j));DB.yk=uid;DB.yt=+b.t||Date.now();yStore();
      V.busy="";V.bulut=null;V.inf="Yedek bu telefona yüklendi.";render();if(DB.oyk!==false)yedekle(true)},
      function(e){V.busy="";V.err="Yüklenemedi: "+errTx(e);render()})}
// yedekteki bilgiler bu telefondakilerle birleştirilir (aynı turnuvanın en yeni hali kalır, hiçbir şey silinmez)
function yedekBirlestir(y){if(!y||typeof y!=="object")return;
  var T=DB.tours||(DB.tours={});for(var id in(y.tours||{})){var a=T[id],b=y.tours[id];if(!a||(+b.updated||0)>(+a.updated||0))T[id]=b}
  var gor={};(DB.lists||[]).forEach(function(l){gor[JSON.stringify(l)]=1});(y.lists||[]).forEach(function(l){if(!gor[JSON.stringify(l)]){(DB.lists||(DB.lists=[])).push(l)}});
  ["orgs","hid"].forEach(function(k){if(!y[k])return;DB[k]=DB[k]||{};for(var id in y[k])if(!DB[k][id])DB[k][id]=y[k][id]});
  for(var k in y)if(DB[k]===undefined)DB[k]=y[k];
  if(!DB.cur&&y.cur&&DB.tours[y.cur])DB.cur=y.cur}
// giriş yapılınca: yedek varsa ve bu telefon eşleşmemişse sor; yoksa hemen yedekle
function uyeGirdi(){var a=myAuth();if(!a||!uye())return;if(DB.yk===a.uid)return;
  api("GET","/yedek/"+a.uid).then(function(d){var b=fr(d.fields);if(V.v==="hesap"&&!V.bulut){V.bulut=b;render()}else{var once=V.v==="orgmail"?V.once:V;V={v:"hesap",once:once,bulut:b};render()}},
    function(e){if(e&&e.st===404)yedekle(true)})}

// store() her değiştiğinde (otomatik yedek açıksa ve telefon eşleşmişse) birkaç saniye sonra yedeklenir
var yZam=null,yStoreAsil=store;
function yStore(){yStoreAsil()}
store=function(){yStoreAsil();try{var a=myAuth();if(uye()&&DB.yk===a.uid&&DB.oyk!==false){clearTimeout(yZam);yZam=setTimeout(function(){yedekle(true)},15000)}}catch(e){}};
if(V.v==="menu")render();   // ana menü uye.js yüklenmeden çizildiyse düğmeler gelsin
