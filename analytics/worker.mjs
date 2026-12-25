const MAX_BODY = 512;
const DAY = 86400000;

const SECURITY = {
  "Cache-Control": "no-store",
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "no-referrer",
  "X-Frame-Options": "DENY",
};
export const dayKey = now => new Date(now + 8 * 3600000).toISOString().slice(0,10);
function json(status,data){
  return new Response(JSON.stringify(data),{status,headers:{...SECURITY,"Content-Type":"application/json; charset=utf-8"}});
}
async function readBounded(request){
  if(!request.body||Number(request.headers.get("content-length")||0)>MAX_BODY)return null;
  const reader=request.body.getReader();let size=0;const chunks=[];
  try{
    for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>MAX_BODY){await reader.cancel();return null;}chunks.push(value);}
    const bytes=new Uint8Array(size);let offset=0;for(const c of chunks){bytes.set(c,offset);offset+=c.length;}
    return JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(bytes));
  }catch{return null;}finally{reader.releaseLock();}
}
async function authenticated(request,secret){
  const auth=request.headers.get("Authorization")||"";
  if(typeof secret!=="string"||secret.length<32||secret.length>256||auth.length>263)return false;
  const enc=new TextEncoder();
  const [actual,expected]=await Promise.all([crypto.subtle.digest("SHA-256",enc.encode(auth)),crypto.subtle.digest("SHA-256",enc.encode("Bearer "+secret))]);
  const a=new Uint8Array(actual),b=new Uint8Array(expected);let diff=0;for(let i=0;i<a.length;i++)diff|=a[i]^b[i];return diff===0;
}
export function valid(body,day){
  return Boolean(body&&typeof body==="object"&&!Array.isArray(body)
    &&Object.keys(body).length===3&&Object.hasOwn(body,"day")&&Object.hasOwn(body,"token")&&Object.hasOwn(body,"version")
    &&body.day===day&&typeof body.token==="string"&&/^[a-f0-9]{64}$/.test(body.token)
    &&typeof body.version==="string"&&/^[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}(?:-[a-z0-9]{1,16})?$/.test(body.version));
}
export async function daily(request,db,now){
  if(!/^application\/json(?:;|$)/i.test(request.headers.get("Content-Type")||""))return json(415,{error:"JSON required"});
  const body=await readBounded(request),day=dayKey(now);
  if(!valid(body,day))return json(400,{error:"Invalid daily report"});
  // Only the date, daily random token and version are stored. No IP or timestamps.
  await db.prepare("INSERT INTO daily_tokens(day,token,version) SELECT ?1,?2,?3 WHERE COALESCE((SELECT active FROM daily_counts WHERE day=?1),0)<20000 OR EXISTS(SELECT 1 FROM daily_tokens WHERE day=?1 AND token=?2) ON CONFLICT(day,token) DO UPDATE SET version=excluded.version WHERE daily_tokens.version<>excluded.version")
    .bind(day,body.token,body.version).run();
  return new Response(null,{status:204,headers:SECURITY});
}
export async function stats(db,now){
  const day=dayKey(now);
  const [total,versions,history]=await Promise.all([
    db.prepare("SELECT active FROM daily_counts WHERE day=?").bind(day).first(),
    db.prepare("SELECT version,active FROM daily_versions WHERE day=? AND active>0 ORDER BY active DESC,version LIMIT 30").bind(day).all(),
    db.prepare("SELECT day,active FROM daily_counts WHERE day>=? AND day<=? ORDER BY day DESC").bind(dayKey(now-13*DAY),day).all()
  ]);
  return {day,timezone:"Asia/Shanghai",activeToday:total?.active||0,versions:versions.results||[],history:history.results||[],asOf:new Date(now).toISOString(),metric:"daily active installations, approximate"};
}
export async function prune(db,now){
  await db.batch([
    db.prepare("DELETE FROM daily_tokens WHERE day < ?").bind(dayKey(now-2*DAY)),
    db.prepare("DELETE FROM daily_counts WHERE day < ?").bind(dayKey(now-89*DAY)),
    db.prepare("DELETE FROM daily_versions WHERE day < ?").bind(dayKey(now-89*DAY))
  ]);
}
export async function route(request,env,now=Date.now()){
  const path=new URL(request.url).pathname;
  try {
    if(path==="/api/daily"){
      if(!env.DB||typeof env.ADMIN_TOKEN!=="string"||env.ADMIN_TOKEN.length<32)return json(503,{error:"Not ready"});
      if(request.method!=="POST")return json(405,{error:"POST required"});
      return await daily(request,env.DB,now);
    }
    if(path==="/api/admin/stats"){
      if(request.method!=="GET")return json(405,{error:"GET required"});
      if(!await authenticated(request,env.ADMIN_TOKEN))return json(401,{error:"Unauthorized"});
      return json(200,await stats(env.DB,now));
    }
    if(path==="/health"&&request.method==="GET")return json(200,{service:"Shangli daily statistics",ready:Boolean(env.DB)&&typeof env.ADMIN_TOKEN==="string"&&env.ADMIN_TOKEN.length>=32});
    if(path==="/"||path==="/index.html"||path==="/dashboard.js"||path==="/dashboard.css"){
      if(env.ASSETS&&request.method==="GET"){
        const a=await env.ASSETS.fetch(request);
        const headers=new Headers(a.headers);for(const [k,v] of Object.entries(SECURITY))headers.set(k,v);
        headers.set("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'");
        return new Response(a.body,{status:a.status,headers});
      }
    }
    return json(404,{error:"Not found"});
  }catch{return json(503,{error:"Service unavailable"});}
}
export default {fetch(request,env,ctx){return route(request,env);},scheduled(event,env,ctx){ctx.waitUntil(prune(env.DB,Date.now()));}};
