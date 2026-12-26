const fs=require('fs'),vm=require('vm'),assert=require('assert/strict'),path=require('path');
const scripts={};for(const n of ['inspect','fill','submit','confirm','status','badnonce','multiInspect','multiFill','multiSubmit','multiIncomplete','multiWrong','imageFit','imageMeasure','imageRestore','providerModal','providerConfirm','providerCompletion','choiceInspect','choiceFill','choiceSubmit','choiceWrong','blankWrong','attachmentInspect','attachmentFill','attachmentSubmit','attachmentBadName','attachmentBadQuestion','attachmentTextFill','attachmentTextSubmit'])scripts[n]=fs.readFileSync(path.join(process.argv[2],n+'.js'),'utf8');
const origin='https://mooc1.chaoxing.com';
const url=origin+'/mooc-ans/mooc2/work/task?workId=12345';
function node(text='',opts={}){
 return {innerText:text,textContent:text,getClientRects:()=>opts.hidden?[]:[{}],getAttribute:(k)=>opts.attrs?.[k]??null,
 querySelector:()=>null,querySelectorAll:()=>[],closest:()=>null,click:()=>{},...opts};
}
function mock(opts={}){
 let clicks=0,confirmClicks=0,events=0;const window={};
 class TextArea {constructor(){this._value=opts.answer||'';Object.assign(this,node('',{id:'answer99',readOnly:false,disabled:false,ownerDocument:{defaultView:w},dispatchEvent:()=>events++}));}get value(){return this._value}set value(s){this._value=s}}
 const w={HTMLTextAreaElement:TextArea,Event:class{constructor(t){this.type=t}}};
 const editor=new TextArea();
 const q=node('',{id:'question99',attrs:{data:'99'},querySelector:(s)=>{
   if(s==='.colorShallow')return node(opts.type||'简答题');if(s==='.mark_name')return node('1. Synthetic question');
   if(s==='.qtContent')return node('Synthetic question');if(s==='.stuAnswerContent,.stuAnswer,.studentAnswer')return opts.history?node():null;return null;
 },querySelectorAll:s=>s==='textarea'?[editor]:[]});
 const submit=node(opts.submitLabel||'提交作业',{click:()=>clicks++});
 const prompt=node('确认提交作业吗'),confirm=node('确认',{click:()=>confirmClicks++});
 const dialog=node('',{querySelectorAll:s=>s==='p,span,div'?[prompt]:[confirm]});
 const row=node('',{attrs:{data:'/mooc-ans/mooc2/work/task?workId=12345'},querySelector:s=>s==='.work-icon'?node():s==='.overHidden2'?node('Synthetic homework'):s==='.status'?node(opts.status||'未交'):s==='.time'&&opts.due?node(opts.due):null});
 const document={readyState:opts.readyState||'complete',title:'Synthetic homework',querySelectorAll:s=>{
   if(s==='li')return opts.duplicate?[row,row]:[row];
   if(s==='p,span,div,h2,h3')return opts.closed?[node('Submission closed')]:[];
   if(s==='p,span,div')return opts.formDue?[node(opts.formDue)]:[];
   if(s==='.questionLi')return opts.multi?[q,q]:[q];
   if(s.startsWith('h1,'))return opts.wrongTitle?[]:[node('Synthetic homework')];
   if(s.startsWith('[role=dialog]'))return opts.dialog?[dialog]:[];
   if(s.startsWith('button,a,'))return opts.duplicateButton?[submit,submit]:[submit];return [];
 }};
 if(opts.wrongTitle)document.title='Wrong item';
 class DOMParser{parseFromString(s){return{body:{textContent:s.replace(/<[^>]*>/g,''),querySelector:()=>/<img|<video|<audio/i.test(s)?{}:null,querySelectorAll:()=>[...s.matchAll(/<([a-z]+)[^>]*>/gi)].map(x=>({tagName:x[1].toUpperCase()}))}}}}
 const context={window,document,location:new URL(opts.url||url),URL,DOMParser,getComputedStyle:()=>({display:'block',visibility:'visible'})};
 const run=n=>JSON.parse(JSON.stringify(vm.runInNewContext(opts.doWork?scripts[n].replace('"/mooc-ans/mooc2/work/task"','"/mooc-ans/mooc2/work/dowork"'):scripts[n],context)));return {run,editor,context,counts:()=>({clicks,confirmClicks,events})};
}
let f=mock();
assert.equal(f.run('inspect').state,'ready');
assert.deepEqual(f.counts(),{clicks:0,confirmClicks:0,events:0});
assert.equal(f.editor.value,'');
assert.equal(f.run('submit').state,'blocked');
assert.equal(f.run('fill').state,'filled');
assert.equal(f.editor.value,'User supplied text <literal>');
assert.equal(f.counts().clicks,0);
assert.equal(f.run('badnonce').state,'blocked');
assert.equal(f.run('submit').state,'awaiting-receipt');
assert.equal(f.counts().clicks,1);
assert.equal(f.run('submit').state,'blocked');
assert.equal(f.counts().clicks,1);
assert.equal(f.run('confirm').state,'blocked');
assert.equal(mock({multi:true}).run('inspect').reason,'question-identity');
assert.equal(mock({answer:'previous answer'}).run('fill').reason,'existing-or-unavailable');
assert.equal(mock({answer:'<img src=x>'}).run('inspect').reason,'existing-response');
assert.equal(mock({history:true}).run('inspect').reason,'existing-response');
assert.equal(mock({type:'单选题'}).run('inspect').reason,'ambiguous-choice');
assert.equal(mock({duplicateButton:true}).run('inspect').reason,'missing-or-ambiguous-submit');
assert.equal(mock({wrongTitle:true}).run('inspect').reason,'title-unverified');
assert.equal(mock({url:'https://fake.example/mooc-ans/mooc2/work/task?workId=12345'}).run('inspect').reason,'untrusted-route');
assert.equal(mock({url:url.replace('12345','22222')}).run('inspect').reason,'work-identity');
f=mock({dialog:true});f.run('fill');f.run('submit');assert.equal(f.run('confirm').state,'awaiting-receipt');
assert.equal(f.run('confirm').state,'blocked');assert.equal(f.counts().confirmClicks,1);
assert.equal(mock({url:origin+'/mooc2/work/list',status:'未交'}).run('status').state,'not-submitted');
assert.equal(mock({url:origin+'/mooc2/work/list',status:'待批阅'}).run('status').state,'submitted');
assert.equal(mock({url:origin+'/mooc2/work/list',status:'未知'}).run('status').state,'unknown');
assert.equal(mock({url:origin+'/mooc2/work/list',status:'已交',duplicate:true}).run('status').state,'unknown');
assert.equal(mock({url:origin+'/mooc2/work/list',status:'未知'}).run('status').matched,true);
assert.equal(mock({url:origin+'/mooc2/work/list',due:'截止时间：2027-01-15 23:59'}).run('status').deadline,'2027-01-15 23:59');
assert.equal(mock({url:origin+'/mooc2/work/list',due:'2027-01-15 23:59'}).run('status').deadline,'');
assert.equal(mock({formDue:'截止时间：2027-01-15 23:59'}).run('inspect').deadline,'2027-01-15 23:59');
for(const status of ['To be Submitted','TO BE SUBMITTED'])assert.equal(mock({url:origin+'/mooc2/work/list',status}).run('status').state,'not-submitted');
for(const status of ['Submitted','To be Reviewed','Reviewed','Completed','To be marked'])assert.equal(mock({url:origin+'/mooc2/work/list',status}).run('status').state,'submitted');
assert.equal(mock({url:origin+'/mooc2/work/list',status:'Not Submitted'}).run('status').state,'unknown');
for(const label of ['Deadline','Due','End time'])assert.equal(mock({url:origin+'/mooc2/work/list',due:label+': 2027-01-15 23:59'}).run('status').deadline,'2027-01-15 23:59');
assert.equal(mock({formDue:'Deadline: 2027-01-15 23:59'}).run('inspect').deadline,'2027-01-15 23:59');
assert.equal(mock({submitLabel:'Submit'}).run('inspect').state,'ready');
assert.equal(mock({submitLabel:'Submit',closed:true}).run('inspect').reason,'submission-closed');
assert.equal(mock({doWork:true,url:url.replace('/task','/dowork'),submitLabel:'Submit'}).run('inspect').state,'ready');

function multi(opts={}){
 const window={scrollX:0,scrollY:0,innerWidth:412,innerHeight:800,visualViewport:{width:412,height:800,offsetLeft:0,offsetTop:0}};
 let writes=0,submits=0,confirmed=0,modalOpen=false;
 class TA{constructor(){this._value=opts.existing||'';Object.assign(this,node('',{id:'answer102',readOnly:false,disabled:false,ownerDocument:{defaultView:w},dispatchEvent:()=>writes++}));}get value(){return this._value;}set value(t){this._value=t;}}
 const w={HTMLTextAreaElement:TA,Event:class{constructor(t){this.type=t}}};const editor=new TA();
 function judge(id){
    const options={};let sel=opts.existingJudge===id?'TRUE':'';
    for(const [letter,value] of [['A','TRUE'],['B','FALSE']]){
      const label=node(letter,{getAttribute:k=>k==='class'?'choice'+id+' num_option fl'+(sel===value?(opts.unknownClass?' weird':' check_answer'):''):null});
      const answer=node(value);
      const radio=node('',{tagName:'DIV',getAttribute:k=>k==='class'?'clearfix answerBg':null,
        querySelectorAll:s=>s==='span.choice'+id+'.num_option'?[label]:s==='.answer_p'?[answer]:[],
        click:()=>{sel=value;writes++;}});
      options[value]=radio;
    }
    const q=node('',{id:'question'+id,attrs:{data:id},querySelector:s=>s==='.colorShallow'?node('(判断题)'):s==='.qtContent'?node('Synthetic judgment'):null,
       querySelectorAll:s=>s==='[role=radio]'?[options.TRUE,options.FALSE]:[]});
    return {q,selected:()=>sel};
 }
 const a=judge('100'),b=judge('101');
 const parent={isConnected:true,insertBefore(img,next){img.parentNode=this;}};
 const img=node('',{complete:!opts.missing,naturalWidth:opts.missing?0:816,naturalHeight:120,parentNode:parent,nextSibling:null,style:{cssText:''},getAttribute:()=>null,removeAttribute(){},setAttribute(){},
    getBoundingClientRect:()=>window.__uniOneCxFormulaPreview?{left:15,top:200,width:374,height:55}:{left:0,top:500,width:816,height:120}});
 const stem=node('Synthetic question',{querySelectorAll:s=>s==='img'&&opts.image?[img]:[]});
 const q3=node('',{id:'question102',attrs:{data:'102'},querySelector:s=>s==='.colorShallow'?node('(简答题)'):s==='.qtContent'?stem:null,querySelectorAll:s=>s==='textarea'?[editor]:[]});
 const button=node('Submit',{click:()=>{submits++;if(opts.provider)modalOpen=true;}});
 const popOk=node('Submit',{tagName:'A',click:()=>{confirmed++;modalOpen=false;}});
 const popNo=node('Cancel',{tagName:'A'});
 const pop=node('',{querySelectorAll:s=>s==='#workpopFocus'?[node('Tip')]:s==='#popcontent'?[node(opts.providerPrompt||'Submit？')]:s==='#popok'?[popOk]:s==='#popno'?[popNo]:[]});
 const verification=node('',{getAttribute:k=>k==='id'?'captcha-verify':null,matches:()=>true});
 const doc={readyState:opts.readyState||'complete',title:'Synthetic homework',body:{appendChild(){}},createElement:()=>({style:{},appendChild(img){img.parentNode=this;},remove(){},getContext(){throw new Error('cross origin')}}),
  querySelectorAll:s=>s==='#workpop'?modalOpen?[pop]:[]:s==='input,button,[role=dialog],.modal,.layui-layer,.maskDiv,.popDiv,.pop-div'?opts.verification?[verification]:[]:s==='.questionLi'?[a.q,b.q,q3]:s==='.infoHead'?[node(opts.time||'Number of questions: 3 Total score: 30\n\nTime:12-23 14:31to12-27 14:31\n\n uncommitted')]:s.startsWith('h1,')?[node('Synthetic homework')]:s.startsWith('button,a,')?[button]:[]};
 class DOMParser{parseFromString(s){return{body:{textContent:s,querySelector:()=>null,querySelectorAll:()=>[]}}}}
 const context={window,document:doc,location:new URL(url.replace('/task','/dowork')),URL,DOMParser,getComputedStyle:()=>({display:'block',visibility:'visible'})};
 return {run:n=>JSON.parse(JSON.stringify(vm.runInNewContext(scripts[n],context))),counts:()=>({writes,submits}),a,b,editor,img,parent,window,confirmed:()=>confirmed};
}
let m=multi();
assert.equal(m.run('multiInspect').state,'ready');
assert.equal(m.run('multiInspect').questions.length,3);
assert.deepEqual(m.run('multiInspect').questions.map(x=>x.kind),['judge','judge','text']);
assert.equal(m.run('multiInspect').start,'12-23 14:31');
assert.equal(m.run('multiInspect').end,'12-27 14:31');
assert.deepEqual(m.counts(),{writes:0,submits:0});
assert.equal(m.run('multiIncomplete').reason,'incomplete-answers');assert.deepEqual(m.counts(),{writes:0,submits:0});
assert.equal(m.run('multiWrong').reason,'incomplete-answers');assert.deepEqual(m.counts(),{writes:0,submits:0});
assert.equal(m.run('multiSubmit').state,'blocked');
assert.equal(m.run('multiFill').state,'filled');
assert.equal(m.a.selected(),'TRUE');assert.equal(m.b.selected(),'FALSE');assert.equal(m.editor.value,'Synthetic free answer');
assert.equal(m.counts().submits,0);
assert.equal(m.run('multiSubmit').state,'awaiting-receipt');assert.equal(m.counts().submits,1);assert.equal(m.run('multiSubmit').state,'blocked');
assert.equal(multi({existing:'prior'}).run('multiFill').reason,'existing-or-unavailable');
assert.equal(multi({existingJudge:'101'}).run('multiFill').reason,'existing-or-unavailable');
m=multi({unknownClass:true});assert.equal(m.run('multiFill').reason,'selection-unverified');assert.equal(m.counts().submits,0);
m=multi({image:true,missing:true});assert.equal(m.run('multiInspect').state,'review');assert.equal(m.run('multiFill').reason,'question-images-missing');assert.deepEqual(m.counts(),{writes:0,submits:0});
m=multi({image:true});const inspected=m.run('multiInspect');assert.equal(inspected.questions[2].images[0].loaded,true);assert.ok(!JSON.stringify(inspected).includes('https://'));
assert.equal(m.run('imageFit').state,'fit');assert.ok(m.img.parentNode!==m.parent);const measured=m.run('imageMeasure');assert.equal(measured.width,374);assert.ok(measured.left+measured.width<412);assert.equal(m.run('imageRestore').state,'restored');assert.equal(m.img.parentNode,m.parent);assert.deepEqual(m.counts(),{writes:0,submits:0});
assert.equal(multi({time:'Time:NOT A DATE'}).run('multiInspect').reason,'deadline-invalid');
assert.equal(mock({readyState:'loading'}).run('inspect').state,'waiting');
assert.equal(multi({readyState:'interactive'}).run('multiInspect').reason,'document-loading');
assert.equal(multi({time:'Number of questions: 10 Total score: 100\\nTime:12-23 14:31to12-27 14:31'}).run('multiInspect').reason,'question-count-mismatch');
assert.equal(multi({existingJudge:'101'}).run('multiInspect').reason,'existing-response');
m=multi({provider:true});
assert.equal(m.run('providerModal').state,'blocked');
assert.equal(m.run('multiFill').state,'filled');assert.equal(m.run('providerConfirm').state,'blocked');
assert.equal(m.run('multiSubmit').state,'awaiting-receipt');assert.equal(m.confirmed(),0);
assert.equal(m.run('providerCompletion').state,'overlay-active');
assert.equal(m.run('providerModal').state,'confirmation-required');assert.equal(m.confirmed(),0);
assert.equal(m.run('providerConfirm').state,'awaiting-receipt');assert.equal(m.confirmed(),1);
assert.equal(m.run('providerConfirm').state,'blocked');assert.equal(m.confirmed(),1);
assert.equal(m.run('providerCompletion').state,'clear');
m=multi({provider:true,providerPrompt:'Unfinished questions. Submit?'});m.run('multiFill');m.run('multiSubmit');
assert.equal(m.run('providerModal').reason,'unexpected-provider-prompt');assert.equal(m.run('providerConfirm').state,'blocked');assert.equal(m.confirmed(),0);
m=multi({provider:true});m.run('multiFill');m.run('multiSubmit');m.editor.value='different';
assert.equal(m.run('providerModal').reason,'review-mismatch');assert.equal(m.run('providerConfirm').state,'blocked');assert.equal(m.confirmed(),0);
assert.equal(multi({verification:true}).run('providerCompletion').state,'verification-required');
assert.equal(multi().run('providerCompletion').state,'clear');
console.log('108 Chaoxing normal-page guards passed, including exact provider modal two-stage confirmation and verification blocker');

function choices(opts={}){
 const window={};let mutations=0,submits=0;
 const w={Event:class{constructor(t){this.type=t}},HTMLInputElement:class{
   constructor(id,v){this.id=id;this._v=v;this.tagName='INPUT';this.ownerDocument={defaultView:w};this.getClientRects=()=>[{}];this.getAttribute=k=>k==='name'?id:k==='type'?'text':null;this.dispatchEvent=()=>mutations++;}
   get value(){return this._v;}set value(v){this._v=v;}
 }};
 function choice(id,isMulti){
    let selected=opts.preselected&&id==='201'?'A':'';
    const nodes=['A','B','C'].map((letter,i)=>{
      const name=['Alfa','Beta','Gamma'][i];
      const badge=node(letter,{getAttribute:k=>k==='class'?'choice'+id+' num_option fl'+(selected.includes(letter)?' check_answer':''):null});
      const answer=node(name,{innerText:opts.changed&&letter==='B'&&id==='201'?'Different content':name,querySelector:()=>opts.optionImage&&i===2?{}:null});
      return node('',{tagName:'DIV',getAttribute:k=>k==='class'?'clearfix answerBg':k==='aria-disabled'&&opts.disabled&&i===0?'true':null,
       querySelectorAll:s=>s==='span.choice'+id+'.num_option'?[badge]:s==='.answer_p'?[answer]:[],
       click:()=>{mutations++;selected=isMulti?selected.includes(letter)?selected.replace(letter,''):selected+letter:letter;}});
    });
    return {q:node('',{id:'question'+id,attrs:{data:id},querySelector:s=>s==='.colorShallow'?node(opts.unknownType&&id==='221'?'编程题':opts.expanded?(isMulti?'（多选题，3分）':'（单选题，3分）'):(isMulti?'多选题':'单选题')):s==='.qtContent'?node(opts.expanded?'Synthetic problem '+id:'Synthetic options'):s==='.mark_name'?node('Synthetic homework'):null,
      querySelectorAll:s=>s===(isMulti?'[role=checkbox]':'[role=radio]')?(opts.ambiguous&&id==='202'?[nodes[0],nodes[0]]:nodes):[]}), selected:()=>selected};
 }
 const a=choice('201',false),b=choice('202',true);
 const blanks=[new w.HTMLInputElement('answer203_1',opts.savedBlank?'previous':''),new w.HTMLInputElement(opts.wrongId?'answer999_2':'answer203_2','')];
 const q=node('',{id:'question203',attrs:{data:'203'},querySelector:s=>s==='.colorShallow'?node('填空题'):s==='.qtContent'?node('Synthetic blanks'):null,querySelectorAll:s=>s==='input,textarea'?blanks:[]});
 const submit=node('Submit',{click:()=>submits++});
 const rows=[a.q,b.q,q];if(opts.expanded)for(let i=204;i<=221;i++)rows.push(choice(String(i),false).q);
 if(opts.hidden)rows[rows.length-1].getClientRects=()=>[];
 const doc={readyState:'complete',title:'Synthetic homework',querySelectorAll:s=>s==='.questionLi'?(opts.partial?[a.q]:rows):s==='.infoHead'&&opts.expanded?[node('共21题')]:s.startsWith('h1,')?[node('Synthetic homework')]:s.startsWith('button,a,')?[submit]:[]};
 class DOMParser{parseFromString(){return {body:{querySelector:()=>null,querySelectorAll:()=>[]}};}}
 const context={window,document:doc,location:new URL(url.replace('/task','/dowork')),URL,DOMParser,getComputedStyle:()=>({display:'block',visibility:'visible'})};
 return {run:n=>JSON.parse(JSON.stringify(vm.runInNewContext(scripts[n],context))),count:()=>({mutations,submits}),a,b,blanks};
}
let c=choices();let view=c.run('choiceInspect');
assert.equal(view.state,'ready');
assert.deepEqual(view.questions.map(x=>x.kind),['single','multi','blank']);
assert.equal(view.questions[1].choices[2].text,'Gamma');
assert.deepEqual(view.questions[2].blankIds,['answer203_1','answer203_2']);
assert.deepEqual(c.count(),{mutations:0,submits:0});
assert.equal(c.run('choiceWrong').reason,'incomplete-answers');
assert.equal(c.run('blankWrong').reason,'incomplete-answers');
assert.deepEqual(c.count(),{mutations:0,submits:0});
assert.equal(c.run('choiceSubmit').reason,'review-mismatch');
assert.equal(c.run('choiceFill').state,'filled');
assert.equal(c.a.selected(),'B');assert.equal(c.b.selected(),'AC');
assert.deepEqual(c.blanks.map(x=>x.value),['first','second value']);
assert.equal(c.count().submits,0);
assert.equal(c.run('choiceSubmit').state,'awaiting-receipt');
assert.equal(c.run('choiceSubmit').state,'blocked');assert.equal(c.count().submits,1);
for(const key of ['preselected','savedBlank'])assert.equal(choices({[key]:true}).run('choiceInspect').reason,'existing-response');
assert.equal(choices({ambiguous:true}).run('choiceInspect').reason,'unsupported-choice');
assert.equal(choices({wrongId:true}).run('choiceInspect').reason,'ambiguous-blanks');
assert.equal(choices({disabled:true}).run('choiceInspect').reason,'choice-disabled');
assert.equal(choices({optionImage:true}).run('choiceInspect').reason,'unsupported-choice');
c=choices({changed:true});assert.equal(c.run('choiceFill').reason,'incomplete-answers');assert.deepEqual(c.count(),{mutations:0,submits:0});
c=choices();c.run('choiceFill');c.blanks[0].value='changed';assert.equal(c.run('choiceSubmit').reason,'review-mismatch');assert.equal(c.count().submits,0);
console.log('Native single-choice, multi-choice, numbered blanks: exact choices/identity, no pre-existing overwrite, two-phase review and duplicate guard passed.');

function richAttachment(opts={}){
 let writes=0,submits=0;
 const window={};let backing={value:'',id:'answer99',disabled:false,readOnly:false,getClientRects:()=>[]};
 const hasNonText=s=>/(iframe|img|video|audio)/.test(s);
 const attrsOf=e=>({attrs:e.attrs,className:e.className,parentClass:e.parentElement?.className});
 const w={Event:class{constructor(t){this.type=t}}};
 const element=tag=>{
   const e={tagName:tag.toUpperCase(),attrs:{},className:'',style:{},children:[],
     setAttribute(k,v){this.attrs[k]=v;},getAttribute(k){return this.attrs[k]??null;},
     appendChild(ch){ch.parentElement=this;this.children.push(ch);},
     get classList(){return {contains:key=>this.className.split(/\\s+/).includes(key)}}
   };
   return e;
 };
 const owner={createElement:element,defaultView:w};
 const editor=element('div');
 editor.ownerDocument=owner;editor.getClientRects=()=>[{}];editor.isContentEditable=true;
 editor.innerText='';editor.findFrames=()=>editor.children.flatMap(d=>d.children.filter(x=>x.tagName==='IFRAME'));
 editor.querySelector=s=>s.includes('iframe')?editor.findFrames()[0]||null:null;
 editor.querySelectorAll=s=>s==='iframe'?editor.findFrames():[];
 editor.dispatchEvent=()=>{writes++;if(!opts.dropBacking)backing.value=JSON.stringify({frames:editor.findFrames().map(attrsOf),text:opts.wrongText?"incorrect":editor.innerText});};
 if(opts.existing){const wrap=element('div'),frame=element('iframe');wrap.appendChild(frame);editor.appendChild(wrap);}
 const q=node('',{id:'question99',attrs:{data:'99'},querySelector:s=>s==='.colorShallow'?node('简答题'):s==='.qtContent'?node('Synthetic attachment question'):null,
  querySelectorAll:s=>s==='textarea'?(opts.noBacking?[]:[backing]):s==='[contenteditable=true]'?[editor]:[]});
 const submit=node('Submit',{click:()=>submits++});
 const document={readyState:'complete',title:'Synthetic homework',querySelectorAll:s=>s==='.questionLi'?[q]:s.startsWith('h1,')?[node('Synthetic homework')]:s.startsWith('button,a,')?[submit]:[]};
 class DOMParser{
   parseFromString(src){
     let frames=[],text='';try{const data=JSON.parse(src);text=data.text;frames=data.frames.map(d=>{const parent=element('div'),frame=element('iframe');parent.className=d.parentClass;frame.className=d.className;frame.attrs=d.attrs;parent.appendChild(frame);return frame;});}catch(ignored){}
     return {body:{textContent:text,querySelector:s=>s.includes('iframe')?frames[0]||null:null,querySelectorAll:s=>s==='iframe'||s==='*'?frames:[]}};
   }
 }
 const context={window,document,location:new URL(url.replace('/task','/dowork')),DOMParser,URL,getComputedStyle:()=>({display:'block',visibility:'visible'})};
 return {run:n=>JSON.parse(JSON.stringify(vm.runInNewContext(scripts[n],context))),count:()=>({writes,submits}),editor,backing};
}
let at=richAttachment();
assert.equal(at.run('attachmentInspect').questions[0].attachmentCapable,true);
assert.equal(at.run('attachmentBadName').reason,'attachment-invalid');
assert.equal(at.run('attachmentBadQuestion').reason,'attachment-invalid');
assert.deepEqual(at.count(),{writes:0,submits:0});
assert.equal(at.run('attachmentSubmit').reason,'review-mismatch');
assert.equal(at.run('attachmentFill').state,'filled');
assert.equal(at.editor.findFrames().length,1);
assert.equal(at.editor.findFrames()[0].getAttribute('objectid'),'mock-object123');
assert.equal(at.editor.findFrames()[0].getAttribute('src'),'/ananas/common-modules/attachment/insertCloud.html');
assert.equal(at.run('attachmentSubmit').state,'awaiting-receipt');assert.equal(at.run('attachmentSubmit').state,'blocked');assert.equal(at.count().submits,1);
at=richAttachment({noBacking:true});assert.equal(at.run('attachmentInspect').questions[0].attachmentCapable,false);assert.equal(at.run('attachmentFill').reason,'attachment-unsupported');assert.equal(at.count().writes,0);
at=richAttachment({existing:true});assert.equal(at.run('attachmentInspect').reason,'existing-response');assert.equal(at.run('attachmentFill').reason,'existing-or-unavailable');
at=richAttachment({dropBacking:true});assert.equal(at.run('attachmentFill').reason,'editor-mismatch');assert.equal(at.run('attachmentSubmit').state,'blocked');assert.equal(at.count().submits,0);
at=richAttachment();at.run('attachmentFill');at.editor.findFrames()[0].setAttribute('src','https://example.invalid/attachment');assert.equal(at.run('attachmentSubmit').reason,'review-mismatch');assert.equal(at.count().submits,0);
at=richAttachment();at.run('attachmentFill');at.backing.value='';assert.equal(at.run('attachmentSubmit').reason,'review-mismatch');assert.equal(at.count().submits,0);
console.log('Attachment embed guards: explicit official metadata, existing-answer protection, exact editor + backing verification and single final confirmation passed.');

at=richAttachment();assert.equal(at.run('attachmentTextFill').state,'filled');assert.equal(at.run('attachmentTextSubmit').state,'awaiting-receipt');
at=richAttachment({wrongText:true});assert.equal(at.run('attachmentTextFill').reason,'editor-mismatch');assert.equal(at.count().submits,0);

// Synthetic 21-item form: Chinese count and scored labels, duplicate assignment
// heading, full supported form, incomplete/hidden and unknown-type guards.
let expanded=choices({expanded:true}),full=expanded.run('choiceInspect');
assert.equal(full.state,'ready');assert.equal(full.questions.length,21);
assert.equal(full.questions[0].prompt,'Synthetic problem 201');
assert.equal(full.questions[20].prompt,'Synthetic problem 221');
assert.equal(full.questions[0].kind,'single');assert.equal(full.questions[1].kind,'multi');
assert.equal(full.questions[2].kind,'blank');
assert.deepEqual(expanded.count(),{mutations:0,submits:0});
for(const partial of [{partial:true},{hidden:true}])assert.equal(choices({expanded:true,...partial}).run('choiceInspect').reason,'question-count-mismatch');
assert.equal(choices({expanded:true,unknownType:true}).run('choiceInspect').reason,'unsupported-question');
console.log('21-question Chinese form, correct stems and unknown/partial form guards passed');
