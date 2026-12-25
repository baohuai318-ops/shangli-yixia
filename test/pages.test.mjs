import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { JSDOM } from "jsdom";

function extract(kind, html) {
    const dom = new JSDOM(html, { url: "https://1906.usst.edu.cn/", runScripts: "outside-only" });
    const { window } = dom;
    Object.defineProperty(window.HTMLElement.prototype, "innerText", {
        configurable: true,
        get() { return this.textContent; }
    });
    window.HTMLElement.prototype.getClientRects = () => [1];
    const script = execFileSync("java", ["-Dstdout.encoding=UTF-8", "-cp", process.argv[2],
        "org.unione.app.PageScriptDump", kind], { encoding: "utf8" });
    const result = JSON.parse(JSON.stringify(window.eval(script)));
    dom.window.close();
    return result;
}

const schoolWork = extract("schoolWork", `
  <div class="homework-section">
    <div class="list-item">
      <div><span class="shorten-title">实验报告</span>
        <activity-time-status>时间: 2026-12-08 20:00 ~ 2026-12-24 23:59</activity-time-status>
      </div>
      <div>个人作业</div>
      <div><a class="detail">已交</a></div>
      <div><a class="detail">已结束</a></div>
    </div>
  </div>`);
assert.deepEqual(schoolWork, {rows:[{title:"实验报告",status:"已交",date:"2026-12-24 23:59"}],partial:false});

const notice = extract("schoolNotices", `
    <div class="bulletin-list-container"><div class="bulletin">
      <div class="bulletin-title"><span ng-bind="bulletin.title">期末安排</span></div>
      <div class="course-name-label"><span ng-bind="getCourseName(bulletin.course_id)">实验课</span></div>
      <span ng-bind="bulletin.created_at | datetime">2026.12.14 08:47</span>
    </div></div>`);
assert.equal(notice.rows[0].course, "实验课");
assert.equal(notice.rows[0].title, "期末安排");
assert.equal(notice.partial, false);
assert.equal(extract("schoolNotices", "<div>正在加载</div>"), null);
assert.deepEqual(extract("schoolNotices", "<div>没有符合条件的搜索结果</div>"), {rows:[],partial:false});

const work = extract("cxWork", `
  <ul><li data="/mooc-ans/mooc2/work/task?workId=123&amp;enc=fixture">
    <div class="work-icon"></div>
    <p class="overHidden2">练习</p>
    <p class="status">待批阅</p>
    <div class="time">剩余10小时</div>
  </li></ul><button>下一页</button>`);
assert.deepEqual(work, {rows:[{id:"123",title:"练习",status:"待批阅",date:""}],partial:true});
assert.equal(JSON.stringify(work).includes("fixture"), false);

const notices = extract("cxNotices", `
  <ul><li><input class="noticeId" value="1"><p class="overHidden2">考试教室</p></li>
  <li><p class="overHidden2">签到</p></li></ul>`);
assert.deepEqual(notices.rows, [{id:"1",title:"考试教室"}]);
console.log("PageScripts: all scenarios passed");

const pageTwo = extract("cxWork", '<li><div class="work-icon"></div><p class="overHidden2">习题</p><span class="time">Due 2026-12-26 23:00</span></li><a href="?page=2">下一页</a>');
assert.equal(pageTwo.nextPage, "https://1906.usst.edu.cn/?page=2");
assert.equal(pageTwo.rows[0].date, "2026-12-26 23:00");
assert.equal(extract("cxNotices",'<div id="stuRenwuListFocusEnd">进行中 已结束</div>'), null);
console.log("Paging and unknown states passed");

const detail=extract("schoolWork", '<div class="homework-section"><div class="list-item"><a class="shorten-title" href="/course/7/homework/8?workId=8">任务</a><div></div><div><span class="detail">未提交</span></div></div></div>');
assert.equal(detail.rows[0].detailUrl,"https://1906.usst.edu.cn/course/7/homework/8?workId=8");
const secret=extract("schoolWork", '<div class="homework-section"><div class="list-item"><a class="shorten-title" href="/course/7/homework/8?token=hidden-fixture">任务</a><div></div><div><span class="detail">未提交</span></div></div></div>');
assert.equal(secret.rows[0].detailUrl,undefined);
assert.equal(JSON.stringify(secret).includes("hidden-fixture"),false);
const cross=extract("schoolWork", '<div class="homework-section"><div class="list-item"><a class="shorten-title" href="https://example.org/assignment/7">任务</a><div></div><div><span class="detail">未提交</span></div></div></div>');
assert.equal(cross.rows[0].detailUrl,undefined);
console.log("Task link scope and secret filtering passed");