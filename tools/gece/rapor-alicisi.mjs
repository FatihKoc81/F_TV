// Cloudflare Worker "ftv-rapor". İki iş yapar:
//  1. POST /r: F TV ve İBRAHİM'in donma, çökme ve açılamama raporlarını KV'ye (R) yazar. Kimlik istemez, yalnız biçime bakar.
//  2. /gece: APEX'in gece bakımı (F_TV apex-gece.yml) raporları okur, son gecenin sonucunu (G) yazar. Yalnız o iş girebilir:
//     GitHub'ın imzalı iş kimliği denetlenir, depoda ya da uygulamada gizli anahtar yoktur.
//  3. POST /play: Play'deki APEX'in sunucusu sahibin hesabı için sonucu okur, işi durdurur ya da açar. Gizli anahtar yoktur: istek tek
//     kullanımlık bir numara taşır, numara o sunucunun kendi adresinden geri sorulur ve yalnız o "ben verdim" derse iş yapılır.
// "acik" anahtarını yalnız APEX (Görevler'deki Durdur / Devam et ve Play'deki sahip hesabı) değiştirir; gece işi onu yalnız okur.
import {githubKimlik} from './github-kimlik.mjs';
const bos=status=>new Response(null,{status});
const json=(status,v)=>Response.json(v,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const PLAY='https://apex-play-api.onrender.com/play/ftv-gece/dogrula',ISLEMLER=['durum','durdur','baslat'];
const TURLER=/^(donma|cokme|acilis|tv-odak)$/;
export const DURUM='durum',ACIK='acik',EN_COK=400,DURUM_SINIR=200000;
export function kur({kimlik=githubKimlik(),now=()=>new Date(),fetchImpl=(...a)=>fetch(...a)}={}){
 async function rapor(request,env){
  const text=await request.text();if(text.length>16000)return bos(413);
  let r;try{r=JSON.parse(text);}catch{return bos(400);}
  const app=String(r?.app||'').slice(0,20),v=String(r?.v||'').slice(0,30),kind=String(r?.kind||'').slice(0,20);
  if(!/^(ftv|ibrahim)$/.test(app)||!TURLER.test(kind))return bos(400);
  const rec={app,v,kind,at:String(r.at||'').slice(0,40),device:String(r.device||'').slice(0,60),trace:String(r.trace||'').slice(0,8000),got:now().toISOString()};
  await env.R.put(rec.got+'-'+app+'-'+Math.random().toString(36).slice(2,8),JSON.stringify(rec),{expirationTtl:60*24*3600});
  return bos(204);
 }
 async function oku(env){
  const adlar=[];let cursor;
  do{const s=await env.R.list({limit:1000,cursor});adlar.push(...s.keys.map(k=>k.name));cursor=s.list_complete?undefined:s.cursor;}while(cursor&&adlar.length<5000);
  // En yeni kayıtlar okunur; sayı sınırı aşılırsa kaçının okunmadığı da söylenir, sessizce atılmaz.
  adlar.sort();const secilen=adlar.slice(-EN_COK),raporlar=[];
  for(let i=0;i<secilen.length;i+=20)raporlar.push(...await Promise.all(secilen.slice(i,i+20).map(async k=>{try{return {...JSON.parse(await env.R.get(k)),anahtar:k};}catch{return null;}})));
  const [acik,durum]=await Promise.all([env.G.get(ACIK),env.G.get(DURUM)]);
  return json(200,{acik:acik!=='hayir',durum:durum?JSON.parse(durum):null,raporlar:raporlar.filter(Boolean),okunmayan:adlar.length-secilen.length});
 }
 async function yaz(request,env){
  const text=await request.text();if(text.length>DURUM_SINIR)return json(413,{error:'durum_buyuk'});
  let v;try{v=JSON.parse(text);}catch{return json(400,{error:'durum_gecersiz'});}
  if(!v||typeof v!=='object'||Array.isArray(v)||typeof v.sonGece!=='object')return json(400,{error:'durum_gecersiz'});
  await env.G.put(DURUM,JSON.stringify(v));return json(200,{ok:true});
 }
 async function play(request,env){
  const text=await request.text();if(text.length>300)return json(413,{error:'istek_gecersiz'});
  let v;try{v=JSON.parse(text);}catch{return json(400,{error:'istek_gecersiz'});}
  const {no,islem}=v??{};if(typeof no!=='string'||!/^[A-Za-z0-9_-]{43}$/.test(no)||!ISLEMLER.includes(islem))return json(400,{error:'istek_gecersiz'});
  const r=await fetchImpl(PLAY,{method:'POST',redirect:'manual',signal:AbortSignal.timeout(20000),headers:{'Content-Type':'application/json'},body:JSON.stringify({no,islem})});
  const c=r.status===200?await r.json().catch(()=>null):null;
  if(c?.ok!==true||c.no!==no||c.islem!==islem)return json(401,{error:'kimlik_gerekli'});
  if(islem!=='durum')await env.G.put(ACIK,islem==='durdur'?'hayir':'evet');
  const [acik,durum]=await Promise.all([islem==='durum'?env.G.get(ACIK):islem==='durdur'?'hayir':'evet',env.G.get(DURUM)]);
  let s=null;try{s=JSON.parse(durum)?.sonGece??null;}catch{}
  return json(200,{acik:acik!=='hayir',sonGece:s&&{gece:s.gece,durum:s.durum,ozet:s.ozet}});
 }
 return {async fetch(request,env){
  const {pathname}=new URL(request.url);
  if(request.method==='POST'&&pathname==='/r')return rapor(request,env);
  if(request.method==='POST'&&pathname==='/play')try{return await play(request,env);}catch{return json(503,{error:'gecici_hata'});}
  if(pathname!=='/gece'||!['GET','PUT'].includes(request.method))return bos(404);
  try{
   if(!await kimlik(request.headers.get('authorization')))return json(401,{error:'kimlik_gerekli'});
   return request.method==='GET'?await oku(env):await yaz(request,env);
  }catch{return json(503,{error:'gecici_hata'});}
 }};
}
export default kur();
