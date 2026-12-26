// Yalnız gece işinin denemesi için: APEX'in gerçek gece kodunu (server/src/ownerTest) bu makinede çalıştırır. GitHub kimliği gerçekten
// denetlenir; Google'ın yerine geçen cevap ornek/<ad>/cozum içindeki hazır dosyalardır. Google'a istek gitmez, hiçbir anahtar kullanılmaz.
import {createServer} from 'node:http';
import {execFileSync} from 'node:child_process';
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {resolve} from 'node:path';
const [apex,ornek]=process.argv.slice(2).map(p=>resolve(p)),al=f=>import(pathToFileURL(apex+'/server/src/ownerTest/'+f));
const [{createOwnerAntigravity,ANTIGRAVITY_AGENT},{createEncryptedMultiStore},{createFtvGece,mountFtvGece}]=await Promise.all([al('antigravity.mjs'),al('multi-engine.mjs'),al('ftv-gece.mjs')]);
const zip=klasor=>{const f=ornek+'/'+klasor+'.zip';execFileSync('python3',['-c','import sys,shutil;shutil.make_archive(sys.argv[2][:-4],"zip",sys.argv[1])',ornek+'/'+klasor,f]);return readFileSync(f);};
let e={},q=Promise.resolve(),n=0;
const db={get:async p=>e[p]??null,transaction:fn=>{const x=q.then(()=>fn({get:async p=>e[p]??null,set:(p,v)=>{e[p]=structuredClone(v);}}));q=x.catch(()=>{});return x;}};
const fetchImpl=async(url,opt={})=>{
 if(url.includes('/openai/'))return Response.json({choices:[{message:{content:'{"uygun":true,"neden":"Deneme cevabı"}'}}]});
 if(url.includes('/files/'))return new Response(zip(n>1?'cozum':process.env.ILK_CEVAP||'cozum'));
 if(opt.method==='POST')return Response.json({id:'v1_deneme_1234567'+(++n),status:'in_progress',agent:ANTIGRAVITY_AGENT,environment_id:'env_deneme_1234567'});
 return Response.json({id:url.split('/').pop(),status:'completed',environment_id:'env_deneme_1234567',usage:{total_tokens:1},steps:[]});
};
const agent=createOwnerAntigravity({storage:createEncryptedMultiStore({db,key:Buffer.alloc(32,1),ownerSub:'deneme'}),env:{APEX_ANTIGRAVITY_API_KEY:'D'.repeat(39)},fetchImpl});
const yollar=[],ekle=m=>(p,...h)=>yollar.push([m,new RegExp('^'+p.replace(':id','([^/]+)')+'$'),h]);
const parser=(req,res,next)=>{let b='';req.on('data',d=>b+=d).on('end',()=>{try{req.body=JSON.parse(b);next();}catch{res.status(400).json({error:'gecersiz_istek'});}});};
mountFtvGece({router:{get:ekle('GET'),post:ekle('POST')},parser,gece:createFtvGece({agent,freeGeminiKey:()=>'deneme',fetchImpl})});
createServer((req,res)=>{
 res.set=v=>{for(const [k,x] of Object.entries(typeof v==='string'?{}:v))res.setHeader(k,x);return res;};res.status=k=>{res.statusCode=k;return res;};res.json=v=>{res.setHeader('content-type','application/json');res.end(JSON.stringify(v));};res.send=v=>res.end(v);
 req.header=k=>req.headers[k];const y=yollar.find(([m,r])=>m===req.method&&r.test(req.url));if(!y)return res.status(404).json({error:'yok'});
 req.params={id:y[1].exec(req.url)[1]};const h=[...y[2]],ileri=()=>h.shift()?.(req,res,ileri);console.log(req.method,req.url);ileri();
}).listen(8787,'127.0.0.1',()=>console.log('deneme sunucusu hazır'));
