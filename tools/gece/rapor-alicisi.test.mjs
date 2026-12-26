import test from 'node:test';
import assert from 'node:assert/strict';
import {kur,DURUM,ACIK} from './rapor-alicisi.mjs';
import {githubKimlik,GECE} from './github-kimlik.mjs';
const b64=v=>Buffer.from(typeof v==='string'?v:JSON.stringify(v)).toString('base64url');
const cift=await crypto.subtle.generateKey({name:'RSASSA-PKCS1-v1_5',modulusLength:2048,publicExponent:new Uint8Array([1,0,1]),hash:'SHA-256'},true,['sign','verify']);
const jwk={...(await crypto.subtle.exportKey('jwk',cift.publicKey)),kid:'k1'};
const T=Date.UTC(2026,11,27,0,0);
export const iddia=(ek={})=>({iss:'https://token.actions.githubusercontent.com',aud:GECE.kitle,repository:GECE.depo,repository_id:GECE.depoNo,ref:GECE.dal,workflow_ref:GECE.is,event_name:'schedule',run_id:'42',nbf:T/1000-5,iat:T/1000-5,exp:T/1000+300,...ek});
const jeton=async(v,h={alg:'RS256',kid:'k1'},k=cift.privateKey)=>{const g=b64(h)+'.'+b64(v);return 'Bearer '+g+'.'+Buffer.from(await crypto.subtle.sign('RSASSA-PKCS1-v1_5',k,new TextEncoder().encode(g))).toString('base64url');};
let istek=0;const jwks=async()=>{istek++;return Response.json({keys:[jwk]});};
const kv=(ilk={})=>{const m=new Map(Object.entries(ilk));return {m,async get(k){return m.get(k)??null;},async put(k,v){m.set(k,v);},async list(){return {keys:[...m.keys()].map(name=>({name})),list_complete:true};}};};
const ortam=()=>({R:kv(),G:kv()});
const w=kur({kimlik:githubKimlik({fetchImpl:jwks,now:()=>T}),now:()=>new Date(T)});
const cagri=(env,method,yol,{body,auth}={})=>w.fetch(new Request('https://x.test'+yol,{method,body:body===undefined?undefined:typeof body==='string'?body:JSON.stringify(body),headers:auth?{authorization:auth}:{}}),env);
test('raporlar: dört tür yazılır (açılamama dahil), bozuk ya da yabancı olan yazılmaz',async()=>{
 const env=ortam();for(const kind of ['donma','cokme','acilis','tv-odak'])assert.equal((await cagri(env,'POST','/r',{body:{app:'ftv',v:'1.0.369',kind,trace:'x',device:'tv api31'}})).status,204);
 assert.equal(env.R.m.size,4);assert.equal(JSON.parse([...env.R.m.values()][0]).device,'tv api31');
 for(const body of ['{',{app:'baska',kind:'cokme'},{app:'ftv',kind:'emir'}])assert.equal((await cagri(env,'POST','/r',{body})).status,400);
 assert.equal((await cagri(env,'POST','/r',{body:'x'.repeat(16001)})).status,413);assert.equal(env.R.m.size,4);assert.equal((await cagri(env,'GET','/r')).status,404);
});
test('gece ucu yalnız doğru işin imzalı kimliğiyle açılır',async()=>{
 const env=ortam(),iyi=await jeton(iddia());assert.equal((await cagri(env,'GET','/gece',{auth:iyi})).status,200);
 for(const v of [{repository:'baska/F_TV'},{repository_id:'1'},{ref:'refs/heads/deneme'},{ref:'refs/pull/3/merge'},{event_name:'pull_request'},{event_name:'pull_request_target'},{workflow_ref:'FatihKoc81/F_TV/.github/workflows/baska.yml@refs/heads/main'},{aud:'sts.amazonaws.com'},{iss:'https://ornek.test'},{exp:T/1000-60},{nbf:T/1000+600}])
  assert.equal((await cagri(env,'GET','/gece',{auth:await jeton(iddia(v))})).status,401,JSON.stringify(v));
 const yabanci=await crypto.subtle.generateKey({name:'RSASSA-PKCS1-v1_5',modulusLength:2048,publicExponent:new Uint8Array([1,0,1]),hash:'SHA-256'},true,['sign','verify']);
 for(const auth of [undefined,'Bearer x',await jeton(iddia(),undefined,yabanci.privateKey),await jeton(iddia(),{alg:'none',kid:'k1'}),await jeton(iddia(),{alg:'RS256',kid:'yok'}),iyi.slice(0,-6)+'AAAAAA'])
  for(const [m,body] of [['GET'],['PUT',{sonGece:{}}]])assert.equal((await cagri(env,m,'/gece',{auth,body})).status,401);
 assert.equal(env.G.m.size,0);assert(istek<=2,'anahtar listesi her istekte yeniden alınmaz');
});
test('okuma raporları, düğmeyi ve son geceyi verir; yazma yalnız durumu değiştirir, düğmeye dokunmaz',async()=>{
 const env=ortam(),auth=await jeton(iddia());await cagri(env,'POST','/r',{body:{app:'ftv',v:'1.0.368',kind:'cokme',trace:'t'}});env.R.m.set('2026-01-01-bozuk','{');
 let v=await (await cagri(env,'GET','/gece',{auth})).json();assert.equal(v.acik,true);assert.equal(v.durum,null);assert.equal(v.raporlar.length,1);assert.equal(v.okunmayan,0);assert(v.raporlar[0].anahtar.includes('-ftv-'));
 env.G.m.set(ACIK,'hayir');assert.equal((await cagri(env,'PUT','/gece',{auth,body:{acik:true,sonGece:{gece:'2026-12-27'}}})).status,200);assert.equal(env.G.m.get(ACIK),'hayir');
 v=await (await cagri(env,'GET','/gece',{auth})).json();assert.equal(v.acik,false);assert.equal(v.durum.sonGece.gece,'2026-12-27');
 for(const body of ['{',[],{x:1},'"a"'])assert.equal((await cagri(env,'PUT','/gece',{auth,body})).status,400);assert.equal(JSON.parse(env.G.m.get(DURUM)).sonGece.gece,'2026-12-27');
});
test('anahtar listesi alınamazsa kapı kapalı kalır',async()=>{
 const kapali=kur({kimlik:githubKimlik({fetchImpl:async()=>new Response('',{status:500}),now:()=>T})});
 assert.equal((await kapali.fetch(new Request('https://x.test/gece',{headers:{authorization:await jeton(iddia())}}),ortam())).status,503);
});
test('Play sunucusu: yalnız o sunucunun "ben verdim" dediği numara işi durdurur ya da açar',async()=>{
 const no='n'.repeat(43),env=ortam();env.G.m.set(DURUM,JSON.stringify({sonGece:{gece:'2026-12-27',durum:'bitti',ozet:'Yeni hata yok.',calisma:'gizli',hatalar:[]},hatalar:{x:1}}));
 const sorulan=[],ile=cevap=>{const x=kur({fetchImpl:async(u,o)=>{sorulan.push([u,JSON.parse(o.body)]);return cevap(JSON.parse(o.body));}});return (govde)=>x.fetch(new Request('https://x.test/play',{method:'POST',body:typeof govde==='string'?govde:JSON.stringify(govde)}),env);};
 const evet=ile(b=>Response.json({ok:true,...b}));
 let r=await evet({no,islem:'durum'});assert.equal(r.status,200);assert.deepEqual(await r.json(),{acik:true,sonGece:{gece:'2026-12-27',durum:'bitti',ozet:'Yeni hata yok.'}});assert.equal(env.G.m.has(ACIK),false);
 assert.deepEqual(sorulan[0],['https://apex-play-api.onrender.com/play/ftv-gece/dogrula',{no,islem:'durum'}]);
 assert.equal((await (await evet({no,islem:'durdur'})).json()).acik,false);assert.equal(env.G.m.get(ACIK),'hayir');assert.equal((await (await evet({no,islem:'baslat'})).json()).acik,true);assert.equal(env.G.m.get(ACIK),'evet');
 for(const c of [()=>Response.json({ok:false},{status:404}),()=>Response.json({ok:false}),()=>Response.json({ok:true,no:'m'.repeat(43),islem:'durdur'}),()=>Response.json({ok:true,no,islem:'durum'}),()=>new Response('evet'),()=>new Response(null,{status:302,headers:{location:'https://baska.test'}})])assert.equal((await ile(c)({no,islem:'durdur'})).status,401);
 assert.equal((await ile(()=>{throw Error('ağ');})({no,islem:'durdur'})).status,503);assert.equal(env.G.m.get(ACIK),'evet');
 const once=sorulan.length;for(const b of ['{','null',{no:'kisa',islem:'durdur'},{no,islem:'sil'},{islem:'durdur'}])assert.equal((await evet(b)).status,400);assert.equal((await evet('x'.repeat(301))).status,413);assert.equal(sorulan.length,once);
});
