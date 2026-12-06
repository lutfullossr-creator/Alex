/* Lug'at daftari: oflayn rejim (v2)
   - ilova qobig'i (index.html, ikonkalar) keshda turadi, internetsiz ham ochiladi
   - sekin internetda (G/H) 2.5 soniyadan keyin keshdagi nusxa ochiladi, yangisi fonda yuklanadi
   - versiya tekshiruvi (?_=...) hech qachon keshdan javob olmaydi
   - API (workers.dev) so'rovlari keshlanmaydi: ilova ularni o'zi localStorage'da saqlaydi */
var C="lugat-pwa-v3",PRE=["./","index.html","manifest.webmanifest","icon-180.png","icon-192.png","icon-512.png"];
var OFF='<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Oflayn</title><body style="font-family:system-ui;background:#0b0f1a;color:#fff;display:grid;place-items:center;min-height:100vh;margin:0;text-align:center;padding:24px"><div><div style="font-size:3rem">📴</div><h2>Internet yo’q</h2><p style="opacity:.8">Ilovani bir marta internetga ulanib oching, shundan keyin oflayn ishlaydi.</p></div>';
self.addEventListener("install",function(e){e.waitUntil(caches.open(C).then(function(c){return Promise.all(PRE.map(function(u){return c.add(new Request(u,{cache:"reload"})).catch(function(){})}))}).then(function(){return self.skipWaiting()}))});
self.addEventListener("activate",function(e){e.waitUntil(caches.keys().then(function(ks){return Promise.all(ks.filter(function(k){return k!==C}).map(function(k){return caches.delete(k)}))}).then(function(){return self.clients.claim()}))});
function cachedHtml(){return caches.match("index.html").then(function(m){return m||caches.match("./")})}
self.addEventListener("fetch",function(e){
 var r=e.request;if(r.method!=="GET")return;
 var u=new URL(r.url);if(u.origin!==location.origin)return;
 if(/[?&]_=/.test(u.search))return;
 if(/[?&]v=/.test(u.search)&&r.mode==="navigate"){ /* "Yangilash" bosilganda: albatta yangi nusxa, eski keshga qaytmaydi */
  e.respondWith(fetch(new Request(r.url,{cache:"reload"})).then(function(res){if(res&&res.ok){var cp=res.clone();caches.open(C).then(function(c){c.put("index.html",cp)})}return res}).catch(function(){return cachedHtml().then(function(m){return m||new Response(OFF,{status:503,headers:{"Content-Type":"text/html; charset=utf-8"}})})}));return}
 var html=r.mode==="navigate"||/\/$/.test(u.pathname)||/index\.html$/.test(u.pathname);
 if(html){
  var net=fetch(r).then(function(res){if(res&&res.ok){var cp=res.clone();caches.open(C).then(function(c){c.put("index.html",cp)})}return res});
  var out=new Promise(function(resolve){
   var done=false;function fin(x){if(!done&&x){done=true;resolve(x)}}
   net.then(fin,function(){cachedHtml().then(function(m){fin(m||new Response(OFF,{status:503,headers:{"Content-Type":"text/html; charset=utf-8"}}))})});
   setTimeout(function(){cachedHtml().then(fin)},2500)});
  e.waitUntil(net.catch(function(){}));
  e.respondWith(out);return}
 e.respondWith(caches.match(r).then(function(m){var n=fetch(r).then(function(res){if(res&&res.ok){var cp=res.clone();caches.open(C).then(function(c){c.put(r,cp)})}return res}).catch(function(){return m});return m||n}))});
