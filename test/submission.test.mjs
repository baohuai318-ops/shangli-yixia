import assert from "node:assert/strict";
import fs from "node:fs";
import {JSDOM} from "jsdom";

const source=fs.readFileSync(process.argv[2],"utf8");
const decode=s=>s.replace(/\\\\/g,"\\");
const script=decode(source.match(/private static final String SCRIPT="""([\s\S]+?)""";/)[1]);
const finalScript=decode(source.match(/private void sendNow\(\)\s*\{[\s\S]+?String js="""([\s\S]+?)"""/)[1]);
const confirmScript=decode(source.match(/private void confirmSchool\(\)\s*\{[\s\S]+?String js="""([\s\S]+?)"""/)[1]);
const wanted="本地合成作业",writing="仅为离线测试的虚构内容";
const base={wanted,writing,names:[],done:[],sending:false,chosen:false};
const failed=[];let count=0;
function testcase(name,fn){try{fn();count++;console.log("PASS "+name);}catch(e){failed.push(name);console.error("FAIL "+name+": "+e.message);}}
function fixture(html){
  const d=new JSDOM(html,{runScripts:"outside-only"}),w=d.window;
  Object.defineProperty(w.HTMLElement.prototype,"innerText",{configurable:true,get(){return this.textContent},set(s){this.textContent=s}});
  w.HTMLElement.prototype.getClientRects=function(){return this.closest("[hidden],.ng-hide")||this.style.display==="none"?[]:[1]};
  const clicks=[];w.document.addEventListener("click",e=>{if(e.target.tagName==="BUTTON")clicks.push(e.target.id||e.target.innerText);});
  return {w,clicks,doc:w.document,close:()=>w.close(),run(conf={}){
    return JSON.parse(JSON.stringify(w.eval(script.replace("SUBMISSION_CONFIG",JSON.stringify({...base,...conf})))));
  },submit(conf={}){
    return w.eval(finalScript.replace("FINAL_CONFIG",JSON.stringify({expected:wanted,writing,names:[],...conf})));
  },confirm(conf={}){
    return w.eval(confirmScript.replaceAll("NO_UPLOAD",String(conf.noUpload??true)).replace("EXPECTED",JSON.stringify(conf.expected??wanted)).replace("WRITING",JSON.stringify(conf.writing??writing)));
  }};
}
const title=(name=wanted,prompt="未提交")=>'<div class="homework-bd"><div class="activity-title homework">'+name+'</div><div class="section-prompt-message">'+prompt+'</div></div>';
const editor=(content="",open=true,button='<button id="first">交卷作业</button><button id="add">添加文件</button>')=>
  '<div id="submit-popup" class="reveal-modal'+(open?' open':'')+'"><div class="simditor-body" contenteditable="true">'+content+'</div>'+button+'</div>';
// Official DOM fixture: the verified school text-only confirmation is not .confirmation-popup.
const confirmModal=(content="确认提交",buttons='<button id="final">提交</button>',id="no-upload-popup",open=true)=>
  '<div id="'+id+'" class="reveal-modal'+(open?' open':'')+'"><p>'+content+'</p>'+buttons+'</div>';
// Labels are extracted rather than guessed so tests keep the exact official controls.
const firstLabel=finalScript.match(/\.trim\(\)===("(?:[^"\\]|\\.)*")/);
const sendLabel=firstLabel?JSON.parse(firstLabel[1]):"交卷作业";
const prepAdd=script.match(/const add=exact\(dialog,"button,a",("(?:[^"\\]|\\.)*")\)/);
const addLabel=prepAdd?JSON.parse(prepAdd[1]):"添加文件";
function form(content="",open=true,buttons='<button id="first">'+sendLabel+'</button><button id="add">'+addLabel+'</button>'){return editor(content,open,buttons);}

testcase("typed editor execCommand and events; no submit click",()=>{
  const f=fixture(title()+form());try{
    const e=f.doc.querySelector(".simditor-body"),events=[];
    for(const ev of ["input","change","keyup"])e.addEventListener(ev,x=>events.push(x.type));
    let command;f.doc.execCommand=(name,show,value)=>{command=[name,show,value];e.innerText=value;return true;};
    assert.equal(f.run().action,"text");assert.deepEqual(command,["insertText",false,writing]);
    assert.equal(e.innerText,writing);assert.deepEqual(events,["input","change","keyup"]);
    assert.equal(f.run({done:["text"]}).state,"ready");assert.deepEqual(f.clicks,[]);
    assert.equal(f.run({done:["text"],names:["图.png"]}).action,"add");assert.deepEqual(f.clicks,["add"]);
  }finally{f.close();}
});
testcase("editor fallback when execCommand unavailable; existing mismatched draft blocks",()=>{
  const f=fixture(title()+form());try{
    const e=f.doc.querySelector(".simditor-body");f.doc.execCommand=undefined;
    let inputs=0;e.addEventListener("input",()=>inputs++);assert.equal(f.run().action,"text");assert.equal(e.innerText,writing);assert.equal(inputs,1);
    e.innerText="不同的现有草稿";assert.equal(f.run().state,"blocked");assert.deepEqual(f.clicks,[]);
  }finally{f.close();}
});
testcase("initial approved click verifies exact title, editor and single button",()=>{
  const f=fixture(title()+form(writing));try{
    assert.equal(f.submit({expected:"另一门作业"}),false);assert.equal(f.submit({writing:"其他文字"}),false);
    assert.deepEqual(f.clicks,[]);assert.equal(f.submit(),true);assert.deepEqual(f.clicks,["first"]);
  }finally{f.close();}
  const dup=fixture(title()+form(writing,true,'<button>'+sendLabel+'</button><button>'+sendLabel+'</button>'));try{assert.equal(dup.submit(),false);assert.deepEqual(dup.clicks,[]);}finally{dup.close();}
});
testcase("meaningful editor whitespace must not be changed",()=>{
  const f=fixture(title()+form("a b"));try{
    assert.equal(f.run({writing:"ab",done:["text"]}).state,"blocked");
    assert.equal(f.submit({writing:"ab"}),false);assert.equal(f.submit({writing:"a b"}),true);
  }finally{f.close();}
  const d=fixture(title()+form("a b",false)+confirmModal());try{
    assert.equal(d.confirm({writing:"ab"}),false);assert.deepEqual(d.clicks,[]);
  }finally{d.close();}
});
testcase("specific no-upload confirmation detection does not click",()=>{
  const f=fixture(title()+form(writing,false)+confirmModal());try{
    assert.equal(f.run({sending:true}).state,"confirm-no-upload");assert.deepEqual(f.clicks,[]);
    assert.notEqual(f.run({sending:true,names:["附件.png"]}).state,"confirm-no-upload");
    assert.notEqual(f.run({sending:false}).state,"confirm-no-upload");
  }finally{f.close();}
});
testcase("approved no-upload final click verifies title, text and one exact button; closes once",()=>{
  const f=fixture(title()+form(writing,false)+confirmModal());try{
    assert.equal(f.confirm({expected:"别的作业"}),false);assert.equal(f.confirm({writing:"不匹配内容"}),false);assert.equal(f.confirm({noUpload:false}),false);
    assert.deepEqual(f.clicks,[]);
    f.doc.getElementById("final").addEventListener("click",()=>f.doc.getElementById("no-upload-popup").classList.remove("open"));
    assert.equal(f.confirm(),true);assert.equal(f.confirm(),false);assert.deepEqual(f.clicks,["final"]);
  }finally{f.close();}
  for(const buttons of ['<button>提交</button><button>提交</button>','<button disabled>提交</button>','<button>取消</button>']){
    const d=fixture(title()+form(writing,false)+confirmModal("确认提交",buttons));try{assert.notEqual(d.run({sending:true}).state,"confirm-no-upload");assert.equal(d.confirm(),false);assert.deepEqual(d.clicks,[]);}finally{d.close();}
  }
  assert.match(source,/!done\.contains\("no-upload-confirm"\)/,"Android orchestration must guard the final confirmation");
  assert.match(source,/done\.add\("no-upload-confirm"\)/,"Android orchestration must journal the final confirmation");
});
testcase("unknown confirmation modals are blocked",()=>{
  const f=fixture(title()+form(writing,false)+confirmModal("确认提交",'<button>提交</button>',"unrelated-popup"));try{
    assert.notEqual(f.run({sending:true}).state,"confirm-no-upload");assert.equal(f.confirm(),false);assert.deepEqual(f.clicks,[]);
  }finally{f.close();}
});
testcase("unknown generic modal must not substitute for the verified no-upload modal",()=>{
  const f=fixture(title()+form(writing,false)+'<div class="confirmation-popup open"><p>确认提交其他事项</p><button id="unrelated">确认</button></div>');try{
    assert.equal(f.confirm({noUpload:true}),false);assert.deepEqual(f.clicks,[]);
  }finally{f.close();}
});
testcase("receipt requires verified submission state and exact assignment",()=>{
  const f=fixture(title()+form(writing));try{
    assert.equal(f.run({sending:true}).state,"wait");
    f.doc.querySelector(".reveal-modal").remove();f.doc.querySelector(".section-prompt-message").textContent="已交付";
    assert.equal(f.run({sending:true}).state,"receipt");
    assert.notEqual(f.run({sending:false}).state,"receipt");
    f.doc.querySelector(".activity-title").textContent="其他作业";assert.notEqual(f.run({sending:true}).state,"receipt");assert.deepEqual(f.clicks,[]);
  }finally{f.close();}
  const list=fixture('<div class="homework-section"><div class="list-item"><span class="shorten-title">'+wanted+'</span><div></div><div><span class="detail">已交</span></div></div></div>');
  try{assert.equal(list.run({sending:true}).state,"receipt");list.doc.querySelector(".homework-section").append(list.doc.querySelector(".list-item").cloneNode(true));assert.notEqual(list.run({sending:true}).state,"receipt");}finally{list.close();}
});
testcase("negative or unverified receipt phrases cannot imply success",()=>{
  for(const phrase of ["尚未提交成功","没有提交成功","是否提交成功？","未能提交成功"]){
    const f=fixture(title(wanted,phrase));try{assert.notEqual(f.run({sending:true}).state,"receipt",phrase);}finally{f.close();}
  }
});
console.log(count+" fixture groups passed; "+failed.length+" failed");
if(failed.length)process.exitCode=1;
