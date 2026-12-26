const fs=require('fs'),path=require('path'),vm=require('vm'),assert=require('assert/strict');
const scripts={};for(const n of ['review','pending','draft','unsubmitted','submitted','guide'])scripts[n]=fs.readFileSync(path.join(process.argv[2],n+'.js'),'utf8');
const host='https://mooc1.chaoxing.com',url=host+'/mooc-ans/mooc2/work/view?workId=12345';
function mock(opts={}){
 let writes=0;
 function node(text='',settings={}){
   return {innerText:text,tagName:'DIV',getClientRects:()=>settings.hidden?[]:[{}],getAttribute:k=>settings.attrs?.[k]??null,
    matches:s=>settings.clas?settings.clas.some(x=>s.split(',').includes(x)):false,querySelector:()=>null,querySelectorAll:()=>[],contains:o=>o===this,
    click:()=>writes++, ...settings};
 }
 const qStem=node('Synthetic teacher question',{querySelectorAll:s=>s==='img'?[node('')]:[]});
 const kind=node('简答题'),answer=node('我的作答：Synthetic answer'),teacher=node('教师评语：Synthetic feedback',{clas:['.pingyu']}),earned=node('得分：7/10');
 const qKids=[qStem,kind,answer,teacher,earned];
 const q=node('',{id:'question99',attrs:{data:'99'},contains:o=>qKids.includes(o),
   querySelector:s=>s.includes('.colorShallow')?kind:null,
   querySelectorAll:s=>s.startsWith('.qtContent')?[qStem]:s.startsWith('.stuAnswerContent')?opts.noAnswer?[]:[answer]:s.startsWith('.pingyu')?[teacher]:s.startsWith('.score')?[earned]:s.startsWith('textarea')?opts.draft?[node('',{value:'Existing draft'})]:[]:[]});
 const rows=[q];
 if(opts.expanded){
   rows.length=0;
   for(let n=1;n<=21;n++){
     const stem=node('Synthetic actual stem '+n);
     const title=node('Synthetic homework');
     rows.push(node('',{id:'question'+(100+n),attrs:{data:String(100+n)},hidden:opts.hidden&&n>1,contains:o=>o===stem||o===title,
       querySelector:s=>s.includes('.colorShallow')?node('单选题（3分）'):null,
       querySelectorAll:s=>s==='.qtContent'?[stem]:s==='.mark_name'?[title]:[]}));
   }
 }
 const score=node(opts.grade||'80',{clas:opts.maxOnly?['.numspan']:['.score']});
 const globalFeedback=node('教师评语：Global feedback',{clas:['.teach-comment']});
 const action=node('重新提交',{tagName:'BUTTON'});
 const guide=node('查看答卷',{tagName:'A',attrs:{href:opts.guideUrl||'/mooc-ans/mooc2/work/view?workId=12345'}});
 const doc={readyState:'complete',title:opts.badTitle?'Unrelated':'Synthetic homework',querySelectorAll:s=>{
    if(s.startsWith('h1,'))return opts.badTitle?[]:[node('Synthetic homework')];
    if(s.startsWith('.questionLi'))return opts.guide?[]:opts.partial?rows.slice(0,1):rows;
    if(s==='.infoHead'&&opts.expanded)return [node('第1/21题')];
    if(s.startsWith('.score'))return opts.guide?[]:[score,earned];
    if(s==='p,span,h3,h4')return opts.conflict?[node('得分：81')]:[];
    if(s.startsWith('.pingyu'))return opts.guide?[]:[teacher,globalFeedback];
    if(s.startsWith('.GrayWord'))return opts.draft?[node('草稿已暂存')]:[];
    if(s.startsWith('button,a,'))return opts.guide?[guide]:opts.action?[action]:[];
    return [];
 }};
 const context={document:doc,location:new URL(opts.url||url),URL,getComputedStyle:()=>({display:'block',visibility:'visible'})};
 return {run:n=>JSON.parse(JSON.stringify(vm.runInNewContext(scripts[n],context))),writes:()=>writes};
}
let m=mock(),r=m.run('review');
assert.equal(r.state,'ready');assert.equal(r.score,'80');assert.equal(r.questions[0].prompt,'Synthetic teacher question');assert.equal(r.questions[0].myAnswer,'Synthetic answer');assert.equal(r.questions[0].score,'7/10');assert.equal(r.questions[0].feedback,'Synthetic feedback');assert.equal(r.feedback,'Global feedback');assert.equal(r.questions[0].images,1);assert.equal(m.writes(),0);
assert.equal(mock({grade:'0'}).run('review').score,'0');
assert.equal(mock({maxOnly:true}).run('review').score,'');
r=mock({conflict:true}).run('review');assert.equal(r.score,'');assert.equal(r.scoreAmbiguous,true);
r=mock().run('pending');assert.equal(r.score,'');assert.equal(r.feedback,'');assert.equal(r.questions[0].score,'');
r=mock({noAnswer:true,draft:true}).run('draft');assert.equal(r.draft,true);assert.equal(r.existing,true);assert.equal(r.questions[0].myAnswer,'Existing draft');assert.equal(r.score,'');
r=mock({action:true}).run('submitted');assert.equal(r.explicitAction,true);
assert.equal(mock({action:true}).run('review').explicitAction,false);
assert.equal(mock({action:true}).run('unsubmitted').explicitAction,false);
for(const bad of [url.replace('12345','54321'),url.replace('https','http'),url.replace('mooc1.chaoxing.com','example.org'),url+'&workId=12345',url+'&workid=12345'])assert.equal(mock({url:bad}).run('review').state,'blocked');
assert.equal(mock({badTitle:true}).run('review').state,'waiting');
m=mock({guide:true,url:url.replace('/view','/task')});r=m.run('guide');assert.equal(r.state,'link');assert.equal(r.url,url);assert.equal(m.writes(),0);
assert.equal(mock({guide:true,url:url.replace('/view','/task'),guideUrl:'https://evil.example/mooc-ans/mooc2/work/view?workId=12345'}).run('guide').state,'waiting');
assert.equal(mock({guide:true,url:url.replace('/view','/task'),guideUrl:'/mooc-ans/mooc2/work/view?workId=999'}).run('guide').state,'waiting');
console.log('32 read-only grade/feedback/draft, exact identity and official-link guards passed; no script clicks');for(const opt of [{expanded:true},{expanded:true,hidden:true}]){
 const fresh=mock(opt),result=fresh.run('unsubmitted');
 assert.equal(result.state,'ready');assert.equal(result.totalQuestions,21);assert.equal(result.questions.length,21);
 assert.equal(result.questions[0].prompt,'Synthetic actual stem 1');
 assert.equal(result.questions[20].prompt,'Synthetic actual stem 21');
 assert.equal(result.limited,false);assert.equal(fresh.writes(),0);
}
const partial=mock({expanded:true,partial:true}).run('unsubmitted');
assert.equal(partial.totalQuestions,21);assert.equal(partial.questions.length,1);assert.equal(partial.limited,true);
console.log('21-question read-only DOM, hidden panels, correct stems and partial count notice passed');
