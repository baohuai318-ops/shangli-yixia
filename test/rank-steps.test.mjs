import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {JSDOM} from "jsdom";
const steps=execFileSync("java",["-Dstdout.encoding=UTF-8","-cp",process.argv[2],"org.unione.app.RankStepsDump"],{encoding:"utf8"});
const cert="https://jwgl.usst.edu.cn/jwglxt/xszsdy/xszsdy_cxXszsdyIndex.html";
const menu="https://jwgl.usst.edu.cn/jwglxt/xtgl/index_initMenu.html";
const header='<table><tr><th></th><th>学号</th><th>姓名</th><th>专业</th></tr></table>';
const row='<tr><td><input type=checkbox></td><td>REDACTED</td><td>REDACTED</td><td>REDACTED</td></tr>';
const grid=(count=1,pager="1-1 共1条")=>'<div class=ui-jqgrid>'+header+'<table class=ui-jqgrid-btable>'+row.repeat(count)+'</table><div class=ui-paging-info>'+pager+'</div></div><button id=owner>在校证明打印</button>';
const modal='<div class=modal><h4 class=modal-title>打印设置</h4><label>打印格式<select><option>学籍证明</option><option>专业排名证明</option></select></label><button id=print>打印</button></div>';
function make(html,url=cert){
 const dom=new JSDOM(html,{url,runScripts:"outside-only"});
 Object.defineProperty(dom.window.HTMLElement.prototype,"innerText",{configurable:true,get(){return this.textContent}});
 dom.window.HTMLElement.prototype.getClientRects=()=>[1];
 return dom;
}
function call(dom,mode,queried=false){return dom.window.eval(steps.replace("MODE",JSON.stringify(mode)).replace("QUERIED",queried?"true":"false"))}
let d=make('<a href="#" id=menu>学生证书打印</a>',menu),clicked=0;d.window.document.getElementById("menu").addEventListener("click",e=>{e.preventDefault();clicked++});
assert.equal(call(d,"nav"),"navigated");assert.equal(clicked,1);d.window.close();
d=make(grid());clicked=0;d.window.document.getElementById("owner").addEventListener("click",()=>clicked++);
assert.equal(call(d,"nav"),"certificate");assert.equal(call(d,"owner"),"owner-selected");assert.equal(clicked,0);
assert.equal(call(d,"owner"),"settings");assert.equal(clicked,1);d.window.close();
d=make(grid(2,"1-2 共2条"));assert.equal(call(d,"owner"),"unverified-owner");assert.equal([...d.window.document.querySelectorAll("input")].some(e=>e.checked),false);d.window.close();
d=make(grid(1,"1-1 共20条"));assert.equal(call(d,"owner"),"unverified-owner");d.window.close();
d=make(grid(1,""));assert.equal(call(d,"owner"),"unverified-owner");d.window.close();
d=make('<button id=q>查询</button>');clicked=0;d.window.document.querySelector("button").addEventListener("click",()=>clicked++);assert.equal(call(d,"owner"),"queried");assert.equal(call(d,"owner",true),"waiting");assert.equal(clicked,1);d.window.close();
d=make(modal);clicked=0;d.window.document.getElementById("print").addEventListener("click",()=>clicked++);
assert.equal(call(d,"print"),"waiting");assert.equal(clicked,0);
assert.equal(call(d,"template"),"template-selected");assert.equal(call(d,"template"),"print-ready");assert.equal(clicked,0);
assert.equal(call(d,"print"),"printed");assert.equal(clicked,1);d.window.close();
d=make(modal, "https://unverified.invalid/jwglxt/xszsdy/cert");assert.equal(call(d,"template"),"waiting");d.window.close();
console.log("RankSteps natural official UI fixtures PASS: menu, own checked row, no multi-record or uncertain scope, actual template and print guard, origin restriction.");
