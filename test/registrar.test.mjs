import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { JSDOM } from "jsdom";

const script = execFileSync("java", ["-Dstdout.encoding=UTF-8", "-cp", process.argv[2],
    "org.unione.app.RegistrarScriptDump"], { encoding: "utf8" });
function scan(html, kind = null) {
    const dom = new JSDOM(html, { runScripts: "outside-only" });
    const { window } = dom;
    Object.defineProperty(window.HTMLElement.prototype, "innerText", {
        configurable: true, get() { return this.textContent; }
    });
    window.HTMLElement.prototype.getClientRects = () => [1];
    const result = JSON.parse(JSON.stringify(window.eval(kind ? script.replace("const wanted = ", "const wanted = "+JSON.stringify(kind)+" || ") : script)));
    window.close();
    return result;
}
assert.equal(scan("<form><input name=password></form>"), null);
assert.equal(scan("<table><tr><th>课程名称</th><th>成绩</th></tr><tr><td colspan=2>暂无结果</td></tr></table>"), null);
let result = scan("<table><tr><th>课程名称</th><th>学年</th><th>学期</th><th>成绩</th><th>学分</th><th>姓名</th></tr><tr><td>课程甲</td><td>2026-2027</td><td>1</td><td>优秀</td><td>3</td><td>不应保存</td></tr></table>");
assert.equal(result.kind, "grades");
assert.equal(result.rows[0].term, "2026-2027 1");
assert.equal(result.rows[0].grade, "优秀");
assert.equal(JSON.stringify(result).includes("不应保存"), false);
result = scan("<div class=ui-jqgrid><table><tr><th>课程名称</th><th>考试时间</th><th>考场</th></tr></table><table class=ui-jqgrid-btable><tr><td>课程乙</td><td>2027-01-11 09:00</td><td>教室甲</td></tr></table></div>");
assert.equal(result.kind, "exams");
assert.equal(result.rows[0].room, "教室甲");
console.log("RegistrarTables: all scenarios passed");
result = scan("<table><tr><th>课程名称</th><th>上课时间</th><th>上课地点</th></tr><tr><td>课程丙</td><td>第2–16周 星期三 第1–2节</td><td>教室乙</td></tr></table>");
assert.equal(result.kind, "schedule");
assert.equal(result.rows[0].room, "教室乙");
result = scan("<table><tr><th>课程名称</th><th>课程模块</th><th>学分</th></tr><tr><td>课程丁</td><td>专业必修</td><td>3</td></tr></table>");
assert.equal(result.kind, "plan");
assert.equal(result.rows[0].requirement, "专业必修");

result=scan("<table><tr><th>课程名称</th><th>修读状态</th><th>学分</th><th>成绩</th></tr><tr><td>课程甲</td><td>未修</td><td>2</td><td></td></tr></table>");
assert.equal(result.rows[0].studyStatus,"未修");
assert.equal(result.rows[0].grade,"");
console.log("Study status passed");

result=scan('<table id="kblist_table"><tr class="timetable_title"><td class="pull-left">2026-2027学年第1学期：课表</td></tr><tr><td>本学期无课程</td></tr></table>');
assert.equal(result.kind,'schedule');assert.equal(result.empty,true);assert.equal(result.complete,true);
assert.equal(scan('<table id="kblist_table"><tr><td>正在加载</td></tr></table>'),null);
result=scan('<div class="ui-jqgrid"><table><tr><th>课程名称</th><th>考试时间</th><th>考场</th></tr></table><table class="ui-jqgrid-btable"><tr><td>考试甲</td><td>2027-01-11 09:00</td><td>教室甲</td></tr></table><button id="next_page">下一页</button></div>');
assert.equal(result.complete,false);
console.log("Explicit empty vs partial pagination passed");
result=scan("<table><tr><th>课程名称</th><th>成绩</th></tr><tr><td>旧表</td><td>60</td></tr></table><table><tr><th>课程名称</th><th>考试时间</th></tr><tr><td>新表</td><td>2027-01-11 09:00</td></tr></table>","exams");
assert.equal(result.kind,"exams");assert.equal(result.rows[0].name,"新表");
console.log("Requested table selection passed");
result=scan("<span>学生姓名：测试甲</span><table><tr><th>课程名称</th><th>成绩</th></tr><tr><td>课程</td><td>90</td></tr></table>");
assert.equal(result.studentName,"测试甲"); console.log("Explicit student name passed");