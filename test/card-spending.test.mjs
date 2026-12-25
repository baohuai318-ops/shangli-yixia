import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {JSDOM} from "jsdom";
const script=execFileSync("java",["-Dstdout.encoding=UTF-8","-cp",process.argv[2],"org.unione.app.CardSpendingScriptDump"],{encoding:"utf8"});
const official="https://ecard.usst.edu.cn/epay/myepay/index";
const head="<tr><th>创建时间</th><th>名称</th><th>对方</th><th>金额</th><th>状态</th><th>操作</th></tr>";
const row="<tr><td><span>2026.12.25</span><br>124437</td><td>POS消费</td><td>1100第四食堂1楼</td><td>9.60</td><td>交易成功</td><td><a href='/bill/PRIVATE_BILL_ID'>详情</a></td></tr>";
function table(rows){return "<table>"+head+rows+"</table>";}
function run(html,url=official){
 const d=new JSDOM(html,{url,runScripts:"outside-only"});
 const result=JSON.parse(JSON.stringify(d.window.eval(script)));
 d.window.close();
 return result;
}
const good=run("<div id=all>"+table(row)+"</div><div id=success>"+table(row.repeat(3))+"</div>");
assert.equal(good.state,"recent");
assert.equal(good.rows.length,1);
assert.equal(good.rows[0].created,"2026.12.25124437");
assert.equal(good.rows[0].name,"POS消费");
assert.equal(good.rows[0].counterparty,"1100第四食堂1楼");
assert.equal(JSON.stringify(good).includes("PRIVATE_BILL_ID"),false);
assert.equal(run("<div id=other>"+table(row)+"</div>").state,"pending");
assert.equal(run("<div id=all>"+table(row)+"</div>","https://ecard.usst.edu.cn/epay/consume/query?pageNo=1&tabNo=1").state,"pending");
assert.equal(run("<div id=all>"+table(row)+"</div>","https://untrusted.example/epay/myepay/index").state,"pending");
assert.equal(run("<div id=all>"+table(row)+table(row)+"</div>").state,"pending");
assert.equal(run("<div id=all>"+table(row.repeat(8))+"</div>").rows.length,6);
assert.equal(run("<div id=all>"+table("<tr><td colspan=6>暂无交易记录</td></tr>")+"</div>").empty,true);
assert.equal(run("<div id=all>"+table("<tr><td colspan=6>正在加载</td></tr>")+"</div>").state,"pending");
assert.equal(run("<div id=all>"+table("<tr><td>malformed</td></tr>"+row)+"</div>").ambiguous,true);
console.log("CardSpendingService DOM fixtures PASS: official origin/path, exact #all table, no duplicate tabs/action identifiers, six-row limit, explicit empty vs incomplete.");
