import test from "node:test";
import assert from "node:assert/strict";
import {DatabaseSync} from "node:sqlite";
import {readFileSync} from "node:fs";
import {route,dayKey,stats,prune,valid} from "./worker.mjs";

function env(){
  const db=new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("./schema.sql",import.meta.url),"utf8"));
  const wrapper={prepare(sql){
    const stmt=db.prepare(sql);
    return {bind(...args){
      // D1's numbered ?NNN parameters map to SQLite named/positional parameters.
      const bound=sql.includes("?1")?[Object.fromEntries(args.map((v,i)=>[String(i+1),v]))]:args;
      return {async run(){return stmt.run(...bound)},async first(){return stmt.get(...bound)},async all(){return {results:stmt.all(...bound)}}};
    }};
  },async batch(statements){db.exec("BEGIN");try{const result=[];for(const s of statements)result.push(await s.run());db.exec("COMMIT");return result;}catch(e){db.exec("ROLLBACK");throw e;}}};
  return {DB:wrapper,ADMIN_TOKEN:"a".repeat(48),sqlite:db};
}
const now=Date.parse("2026-12-25T11:00:00Z");
const make=(token,version="0.6.2",when=now)=>({day:dayKey(when),token,version});
const a="a".repeat(64),b="b".repeat(64);
function heartbeat(body,contentType="application/json"){return new Request("https://example.test/api/daily",{method:"POST",headers:{"Content-Type":contentType},body:JSON.stringify(body)});}
function admin(token=""){return new Request("https://example.test/api/admin/stats",{headers:{"Authorization":"Bearer "+token}});}
test("daily deduplication and version redistribution",async()=>{
  const e=env();assert.equal((await route(heartbeat(make(a)),e,now)).status,204);
  assert.equal((await route(heartbeat(make(a)),e,now+60000)).status,204);
  assert.equal((await route(heartbeat(make(b,"0.6.3")),e,now+120000)).status,204);
  const s=await stats(e.DB,now+120000);assert.equal(s.activeToday,2);assert.equal(s.online,undefined);
  assert.equal(s.versions.length,2);assert.equal(s.history[0].active,2);
  assert.equal((await stats(e.DB,now+10*60000)).activeToday,2);
  assert.equal((await route(heartbeat(make(a,"0.6.3")),e,now+180000)).status,204);
  const after=await stats(e.DB,now+180000);assert.equal(after.activeToday,2);assert.equal(after.versions.length,1);
});
test("admin secret required and raw tokens not exposed",async()=>{
  const e=env();await route(heartbeat(make(a)),e,now);
  assert.equal((await route(admin("wrong"),e,now)).status,401);
  const r=await route(admin(e.ADMIN_TOKEN),e,now);assert.equal(r.status,200);const body=await r.text();
  assert(!body.includes(a));assert(!body.includes(e.ADMIN_TOKEN));assert.equal(JSON.parse(body).activeToday,1);
});
test("reject malformed, additional private fields, oversized, wrong day and non-JSON",async()=>{
  const e=env();const bad=[{...make(a),studentId:"test"},make("short"),{...make(a),version:"student-name"},make(a,"0.6.2",now-86400000),{x:"x".repeat(2000)}];
  for(const v of bad)assert.equal((await route(heartbeat(v),e,now)).status,400);
  assert.equal((await route(heartbeat(make(a),"text/plain"),e,now)).status,415);assert.equal((await stats(e.DB,now)).activeToday,0);
});
test("token retention and daily aggregates",async()=>{
  const e=env();const old=now-3*86400000;await route(heartbeat(make(a,"0.6.2",old)),e,old);
  await route(heartbeat(make(b)),e,now);await prune(e.DB,now);
  assert.equal(e.sqlite.prepare("SELECT COUNT(*) n FROM daily_tokens").get().n,1);
  assert.equal(e.sqlite.prepare("SELECT COUNT(*) n FROM daily_counts").get().n,2);
  assert.equal((await stats(e.DB,now)).activeToday,1);
});

test("daily identifiers expire, no precise request time stored, aggregate totals remain",async()=>{
  const e=env();await route(heartbeat(make(a)),e,now);
  await prune(e.DB,now+3*86400000);
  assert.equal(e.sqlite.prepare("SELECT COUNT(*) n FROM daily_tokens").get().n,0);
  assert.equal(e.sqlite.prepare("SELECT SUM(active) n FROM daily_counts").get().n,1);
  assert.equal(e.sqlite.prepare("SELECT SUM(active) n FROM daily_versions").get().n,1);
  assert.deepEqual(e.sqlite.prepare("PRAGMA table_info(daily_tokens)").all().map(x=>x.name),["day","token","version"]);
});
test("strict day rollover and old heartbeat route disabled",async()=>{
  const e=env();
  assert.equal((await route(heartbeat(make(a)),e,now)).status,204);
  const next=now+86400000;
  assert.equal((await route(heartbeat(make(b,"0.6.9",next)),e,next)).status,204);
  assert.equal((await stats(e.DB,next)).activeToday,1);
  assert.equal((await route(new Request("https://example.test/api/heartbeat",{method:"POST",body:"{}"}),e,now)).status,404);
});