package org.unione.app;

/**
 * Strict normal-page support for a verified, unsubmitted subjective/judgment
 * Chaoxing assignment. No network endpoints, credentials, raw HTML, or answers
 * from the existing form are exported. UI must explicitly confirm before fill.
 */
final class CxSubmitScripts {
    private CxSubmitScripts(){}
    private static String quote(String text){
        if(text==null)text="";StringBuilder b=new StringBuilder("\"");
        for(char ch:text.toCharArray())switch(ch){
            case '"' -> b.append("\\\"");case '\\' -> b.append("\\\\");
            case '\n' -> b.append("\\n");case '\r' -> b.append("\\r");case '\t' -> b.append("\\t");
            default -> {if(ch<32||ch>126)b.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)ch));else b.append(ch);}
        }
        return b.append('"').toString();
    }
    static String numericId(String identity){
        if(identity==null)return "";int cut=identity.lastIndexOf("/work/");
        String id=cut>=0?identity.substring(cut+6):identity;
        return id.matches("[0-9]{1,24}")?id:"";
    }
    private static String config(String mode,String title,String identity,String host,String path,String question,String text,String nonce,String confirmText){
        return "{\"mode\":"+quote(mode)+",\"title\":"+quote(title)+",\"workId\":"+quote(numericId(identity))+
                ",\"host\":"+quote(host)+",\"path\":"+quote(path)+",\"question\":"+quote(question)+",\"text\":"+quote(text)+
                ",\"nonce\":"+quote(nonce)+",\"confirmText\":"+quote(confirmText)+"}";
    }
    /** host/path must come from the same user's already verified official route, not a constructed endpoint. */
    static String inspect(String title,String identity,String host,String path){return FORM.replace("CONFIG",config("inspect",title,identity,host,path,"","","",""));}
    /** Must be called only after explicit native confirmation and durable journal protection. */
    static String fill(String title,String identity,String host,String path,String question,String text,String nonce){return FORM.replace("CONFIG",config("fill",title,identity,host,path,question,text,nonce,""));}
    static String submit(String title,String identity,String host,String path,String question,String text,String nonce){return FORM.replace("CONFIG",config("submit",title,identity,host,path,question,text,nonce,""));}
    /** Only an operator-observed exact provider confirmation prompt, never a guessed/substring match. */
    static String confirm(String title,String identity,String host,String path,String question,String text,String nonce,String exactProviderPrompt){return FORM.replace("CONFIG",config("confirm",title,identity,host,path,question,text,nonce,exactProviderPrompt));}
    private static String answers(java.util.Map<String,String> values){
        StringBuilder b=new StringBuilder("{");boolean first=true;
        for(var entry:values.entrySet()){
            if(!first)b.append(',');first=false;b.append(quote(entry.getKey())).append(':').append(quote(entry.getValue()));
        }
        return b.append('}').toString();
    }
    static String fillAll(String title,String identity,String host,String path,java.util.Map<String,String> values,String nonce){
        return FORM.replace("CONFIG",config("fill-all",title,identity,host,path,"",answers(values),nonce,""));
    }
    static String submitAll(String title,String identity,String host,String path,java.util.Map<String,String> values,String nonce){
        return FORM.replace("CONFIG",config("submit-all",title,identity,host,path,"",answers(values),nonce,""));
    }
    static String modalProbe(String title,String identity,String host,String path,java.util.Map<String,String> values,String nonce){
        return FORM.replace("CONFIG",config("modal-probe",title,identity,host,path,"",answers(values),nonce,""));
    }
    static String confirmAll(String title,String identity,String host,String path,java.util.Map<String,String> values,String nonce){
        return FORM.replace("CONFIG",config("confirm-all",title,identity,host,path,"",answers(values),nonce,""));
    }
    static String completionProbe(String title,String identity,String host,String path){
        return COMPLETION.replace("CONFIG",config("completion",title,identity,host,path,"","","",""));
    }
    static String imageRect(String title,String identity,String host,String path,String question,int index){
        return FORM.replace("CONFIG",config("image-rect",title,identity,host,path,question,Integer.toString(index),"",""));
    }
    static String imageFit(String title,String identity,String host,String path,String question,int index){
        return IMAGE.replace("CONFIG",config("fit",title,identity,host,path,question,Integer.toString(index),"",""));
    }
    static String imageMeasure(String title,String identity,String host,String path,String question,int index){
        return IMAGE.replace("CONFIG",config("measure",title,identity,host,path,question,Integer.toString(index),"",""));
    }
    static String imageRestore(String title,String identity,String host,String path,String question,int index){
        return IMAGE.replace("CONFIG",config("restore",title,identity,host,path,question,Integer.toString(index),"",""));
    }
    /** Read the exact list page from the verified authorized course, not arbitrary task context. */
    static String status(String title,String identity,String host,String path){return LIST.replace("CONFIG",config("status",title,identity,host,path,"","","",""));}

    private static final String FORM="""
      (() => {
        const c=CONFIG;
        if(c.mode==='inspect'&&document.readyState!=='complete')return {state:'waiting',reason:'document-loading'};
        const clean=s=>(s||'').replace(/\\s+/g,'').trim();
        const original=s=>String(s||'').replace(/\\r\\n?/g,'\\n').replace(/\\u200b/g,'').trim();
        const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden';
        const block=reason=>({state:'blocked',reason});
        const trusted=location.protocol==='https:'&&location.hostname===c.host&&(location.port===''||location.port==='443')&&
          /^(?:[a-z0-9-]+\\.)*chaoxing\\.com$/.test(c.host)&&location.pathname===c.path&&
          ["/mooc-ans/mooc2/work/task","/mooc-ans/mooc2/work/dowork"].includes(c.path);
        if(!trusted||!/^\\d{1,24}$/.test(c.workId)||!clean(c.title)||c.title.length>300)return block('untrusted-route');
        const url=new URL(location.href);
        if(url.username||url.password||url.searchParams.getAll('workId').length!==1||url.searchParams.get('workId')!==c.workId)return block('work-identity');
        const titles=[...document.querySelectorAll('h1,h2,h3,h4,[class*=title],[class*=Title]')].filter(e=>visible(e)&&clean(e.innerText)===clean(c.title));
        if(!titles.length&&clean(document.title)!==clean(c.title))return block('title-unverified');
        const qs=[...document.querySelectorAll('.questionLi')].filter(visible);
        if(qs.length===0)return {state:'waiting'};
        if(qs.length>40)return block('too-many-questions');
        if(c.mode==='inspect'){
          const head=[...document.querySelectorAll('.infoHead')].filter(visible);
          if(head.length===1){
            const total=original(head[0].innerText).match(/Number of questions\\s*[:：]\\s*([0-9]+)/i);
            if(total&&Number(total[1])!==qs.length)return block('question-count-mismatch');
          }
        }
        const closed=[...document.querySelectorAll('p,span,div,h2,h3')].filter(visible).map(e=>original(e.innerText)).filter(t=>t.length<100);
        if(closed.some(t=>/^(?:Expired|Homework expired|Submission closed|Not available|已截止|已结束|作业已截止|不可提交)$/i.test(t)))return block('submission-closed');
        const containsNonText=e=>!!e?.querySelector?.('img,video,audio,embed,object,iframe,table,a[href],svg,[data-objectid],[data-attachment]');
        const htmlEmpty=s=>{
          const d=new DOMParser().parseFromString(s||'','text/html');
          return !containsNonText(d.body)&&!original(d.body.textContent)&&[...d.body.querySelectorAll('*')].every(e=>/^(?:P|DIV|SPAN|BR)$/.test(e.tagName));
        };
        const idOf=q=>{
          const a=(q.id||'').match(/^question(\\d+)$/),b=(q.getAttribute('data')||'').match(/^(\\d+)$/);
          return a&&b&&a[1]!==b[1]?'':a?.[1]||b?.[1]||'';
        };
        const classes=e=>(e.getAttribute('class')||'').trim().split(/\\s+/).filter(Boolean);
        const selectionClass=s=>s==='check_answer';
        const baseExact=(cls,base)=>base.every(x=>cls.includes(x))&&cls.length===base.length;
        const optionState=(option,letter,id)=>{
          const radioBase=['clearfix','answerBg'],spanBase=['choice'+id,'num_option','fl'];
          const rc=classes(option.node),sc=classes(option.label);
          if(!radioBase.every(x=>rc.includes(x))||!spanBase.every(x=>sc.includes(x)))return 'unknown';
          const aria=option.node.getAttribute('aria-checked');
          const extra=rc.filter(x=>!radioBase.includes(x)).concat(sc.filter(x=>!spanBase.includes(x)));
          if(aria==='true')return 'selected';
          if(extra.length&&extra.every(selectionClass)&&aria!=='false')return 'selected';
          if((aria===null||aria==='false')&&baseExact(rc,radioBase)&&baseExact(sc,spanBase))return 'unselected';
          return 'unknown';
        };
        const photoRect=img=>{
          if(!visible(img)||!img.complete||!(img.naturalWidth>0&&img.naturalHeight>0))return {loaded:false};
          const r=img.getBoundingClientRect();
          if(!(r.width>=1&&r.height>=1&&r.width<=4096&&r.height<=4096))return {loaded:false};
          return {loaded:true,left:r.left+window.scrollX,top:r.top+window.scrollY,width:r.width,height:r.height,viewWidth:window.innerWidth,viewHeight:window.innerHeight};
        };
        const photoData=img=>{
          const rect=photoRect(img);if(!rect.loaded)return rect;
          try{
            const canvas=document.createElement('canvas');
            const scale=Math.min(1,1000/img.naturalWidth,600/img.naturalHeight);
            canvas.width=Math.max(1,Math.round(img.naturalWidth*scale));canvas.height=Math.max(1,Math.round(img.naturalHeight*scale));
            canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);
            const data=canvas.toDataURL('image/png');if(data.startsWith('data:image/png;base64,')&&data.length<200000)rect.data=data.substring(22);
          }catch(ignored){}
          return rect;
        };
        const all=[],seen=new Set();let hasMissing=false,imagesTotal=0,pixelBudget=0;
        for(const q of qs){
          const id=idOf(q);
          if(!/^\\d{1,24}$/.test(id)||seen.has(id))return block('question-identity');
          seen.add(id);
          const rawKind=clean(q.querySelector('.colorShallow')?.innerText).replace(/[（()）]/g,'');
          if(c.mode==='inspect'&&!rawKind)return block('question-type-loading');
          const judge=/^(?:判断题|TrueorFalse|True\\/False)$/i.test(rawKind);
          if(!judge&&!/^(?:简答题|问答题|主观题|论述题|ShortAnswer)$/i.test(rawKind))return block('unsupported-question');
          if(q.querySelector('.stuAnswerContent,.stuAnswer,.studentAnswer'))return block('existing-response');
          const heading=q.querySelector('.mark_name'),stem=q.querySelector('.qtContent'),questionBody=stem||heading;
          if(!questionBody)return block('missing-question-text');
          const prompt=original(questionBody.innerText).slice(0,16000);
          const photos=[...questionBody.querySelectorAll('img')];
          if(!prompt&&!photos.length)return block('missing-question-text');
          if((imagesTotal+=photos.length)>40)return block('too-many-images');
          const images=c.mode==='inspect'?photos.map((img,index)=>({...photoData(img),index})):photos.map((img,index)=>({...photoRect(img),index}));
          hasMissing|=images.some(x=>!x.loaded);
          for(const im of images)if(im.data){pixelBudget+=im.data.length;if(pixelBudget>500000)delete im.data;}
          if(c.mode==='image-rect'&&id===c.question){
            const index=Number(c.text);
            return Number.isInteger(index)&&index>=0&&index<photos.length?{state:'image',...photoRect(photos[index])}:block('image-identity');
          }
          if(judge){
            const radios=[...q.querySelectorAll('[role=radio]')].filter(visible);
            if(radios.length!==2)return block('ambiguous-judgment');
            const options={};
            for(const node of radios){
              if(node.tagName!=='DIV'||node.getAttribute('aria-disabled')==='true'||node.disabled)return block('judgment-disabled');
              const labels=[...node.querySelectorAll('span.choice'+id+'.num_option')].filter(visible),answers=[...node.querySelectorAll('.answer_p')].filter(visible);
              if(labels.length!==1||answers.length!==1)return block('ambiguous-judgment');
              const letter=original(labels[0].innerText),value=original(answers[0].innerText).toUpperCase();
              if(!((letter==='A'&&value==='TRUE')||(letter==='B'&&value==='FALSE'))||options[value])return block('unsupported-judgment');
              options[value]={node,label:labels[0],letter};
            }
            if(!options.TRUE||!options.FALSE)return block('unsupported-judgment');
            const read=()=>{const a=optionState(options.TRUE,'A',id),b=optionState(options.FALSE,'B',id);
              if(a==='unselected'&&b==='unselected')return '';
              if(a==='selected'&&b==='unselected')return 'TRUE';
              if(a==='unselected'&&b==='selected')return 'FALSE';
              return null;
            };
            all.push({id,kind:'judge',prompt,images,q,editor:'judge',read,existing:()=>['TRUE','FALSE'].includes(read()),empty:()=>read()==='',write:value=>{
              if(!['TRUE','FALSE'].includes(value))return false;options[value].node.click();return read()===value;
            }});
          }else{
            const backs=[...q.querySelectorAll('textarea')].filter(e=>e.id==='answer'+id);
            if(backs.length>1)return block('ambiguous-editor');
            const editors=[];
            for(const e of backs)if(visible(e)&&!e.disabled&&!e.readOnly)editors.push({node:e,kind:'textarea'});
            for(const e of q.querySelectorAll('[contenteditable=true]'))if(visible(e)&&e.isContentEditable)editors.push({node:e,kind:'rich'});
            for(const frame of q.querySelectorAll('iframe'))if(visible(frame)){
              try{const d=frame.contentDocument;const e=d?.body;if(d&&e&&e.isContentEditable&&
                  (d.location.origin===location.origin||d.location.href==='about:blank'))editors.push({node:e,kind:'rich'});}
              catch(ignored){}
            }
            if(editors.length!==1)return block('missing-or-ambiguous-editor');
            const editor=editors[0],node=editor.node;
            const read=()=>containsNonText(node)?null:editor.kind==='textarea'?original(node.value):original(node.innerText??node.textContent);
            const empty=()=>read()===''&&backs.every(x=>htmlEmpty(x.value));
            all.push({id,kind:'text',prompt,images,q,editor:editor.kind,read,empty,existing:()=>containsNonText(node)||read()!==null&&read()!==''||backs.some(x=>!htmlEmpty(x.value)),write:value=>{
              const win=node.ownerDocument.defaultView;
              if(editor.kind==='textarea'){
                const setter=Object.getOwnPropertyDescriptor(win.HTMLTextAreaElement.prototype,'value')?.set;
                if(!setter)return false;setter.call(node,value);
              }else node.innerText=value;
              node.dispatchEvent(new win.Event('input',{bubbles:true}));
              node.dispatchEvent(new win.Event('change',{bubbles:true}));
              return read()===original(value);
            }});
          }
        }
        if(c.mode==='image-rect')return block('image-identity');
        const buttons=[...document.querySelectorAll('button,a,[role=button],input[type=submit],input[type=button]')]
          .filter(e=>visible(e)&&!e.disabled&&e.getAttribute('aria-disabled')!=='true'&&/^(?:提交|提交作业|Submit)$/.test(original(e.innerText||e.value)));
        const formTrusted=()=>{
          if(buttons.length!==1)return false;
          for(const item of all){
            const form=buttons[0].closest('form')||item.q.closest('form');
            if(!form)continue;
            try{const action=new URL(form.getAttribute('action')||location.href,location.href);if(action.protocol!=='https:'||action.origin!==location.origin||action.username||action.password)return false;}
            catch(ignored){return false;}
          }
          return true;
        };
        if(c.mode==='inspect'){
          // A partially-rendered judgment/editor can be undecidable without
          // containing an existing answer. Do not report it as a saved response.
          if(all.some(q=>q.existing()))return block('existing-response');
          if(all.some(q=>q.read()===null))return block('editor-state-unverified');
          if(!all.every(q=>q.empty()))return block('existing-response');
          if(buttons.length!==1)return block('missing-or-ambiguous-submit');
          if(!formTrusted())return block('untrusted-form');
          const due=[...document.querySelectorAll('p,span,div')].filter(visible).map(e=>(e.innerText||'').trim())
            .map(t=>t.match(/^(?:截止时间|结束时间|提交截止时间|Deadline|Due|End time|Submission deadline)[：:]?\\s*(20[0-9]{2}[-/.][0-9]{2}[-/.][0-9]{2}\\s+[0-9]{2}:[0-9]{2})(?:\\s*:[0-9]{2})?$/i))
            .filter(Boolean).map(m=>m[1].replace(/[/.]/g,'-'));
          const dates=[...new Set(due)];
          const heads=[...document.querySelectorAll('.infoHead')].filter(visible);
          let start='',end='';
          if(heads.length>1)return block('ambiguous-deadline');
          if(heads.length===1){
            const h=original(heads[0].innerText);
            const spans=[...h.matchAll(/(?:^|\\n)\\s*Time:\\s*([0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2})\\s*to\\s*([0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2})(?=\\s|$)/gi)];
            if(/(?:^|\\n)\\s*Time:/i.test(h)&&spans.length!==1)return block('deadline-invalid');
            if(spans.length===1){start=spans[0][1];end=spans[0][2];}
          }
          return {state:hasMissing?'review':'ready',questionId:all[0].id,prompt:all[0].prompt,editor:all[0].editor,images:false,
            questions:all.map(({id,kind,prompt,images,editor})=>({id,kind,prompt,images,editor})),
            deadline:dates.length===1?dates[0]:'',start,end};
        }
        if(hasMissing)return block('question-images-missing');
        if(!/^[-A-Za-z0-9_]{16,128}$/.test(c.nonce))return block('invalid-confirmation');
        let values;
        if(['fill-all','submit-all','modal-probe','confirm-all'].includes(c.mode)){try{values=JSON.parse(c.text)}catch(ignored){return block('invalid-confirmation');}}
        else if(all.length===1&&c.question===all[0].id)values={[c.question]:c.text};
        else return block('invalid-confirmation');
        if(!values||Object.keys(values).length!==all.length)return block('incomplete-answers');
        let total=0;
        for(const item of all){
          const value=values[item.id];
          if(typeof value!=='string'||!value.trim()||value.length>50000||(total+=value.length)>100000||item.kind==='judge'&&!['TRUE','FALSE'].includes(value))return block('incomplete-answers');
        }
        const ids=all.map(x=>x.id).join(',');
        if(c.mode==='fill'||c.mode==='fill-all'){
          if(window.__uniOneCxSubmission||!all.every(q=>q.empty())||buttons.length!==1)return block('existing-or-unavailable');
          if(!formTrusted())return block('untrusted-form');
          window.__uniOneCxSubmission={work:c.workId,ids,nonce:c.nonce,stage:'filling'};
          for(const item of all){
            if(!item.empty()||!item.write(values[item.id]))return block(item.kind==='judge'?'selection-unverified':'editor-mismatch');
          }
          if(!all.every(item=>item.read()===original(values[item.id])))return block('review-mismatch');
          window.__uniOneCxSubmission.stage='filled';return {state:'filled'};
        }
        const mark=window.__uniOneCxSubmission;
        if(!mark||mark.work!==c.workId||mark.ids!==ids||mark.nonce!==c.nonce||
            !all.every(item=>item.read()===original(values[item.id])))return block('review-mismatch');
        if(c.mode==='submit'||c.mode==='submit-all'){
          if(mark.stage!=='filled'||buttons.length!==1)return block('submit-unavailable');
          if(!formTrusted())return block('untrusted-form');
          mark.stage='clicked';buttons[0].click();return {state:'awaiting-receipt'};
        }
        if(c.mode==='modal-probe'||c.mode==='confirm-all'){
          if(mark.stage!=='clicked')return block('unexpected-confirmation');
          const dialogs=[...document.querySelectorAll('#workpop')].filter(visible);
          if(dialogs.length===0)return c.mode==='modal-probe'?{state:'modal-wait'}:block('confirmation-disappeared');
          if(dialogs.length!==1)return block('unknown-confirmation');
          const modal=dialogs[0],heads=[...modal.querySelectorAll('#workpopFocus')].filter(visible),
            prompts=[...modal.querySelectorAll('#popcontent')].filter(visible),
            ok=[...modal.querySelectorAll('#popok')].filter(visible),
            cancel=[...modal.querySelectorAll('#popno')].filter(visible);
          if(heads.length!==1||prompts.length!==1||ok.length!==1||cancel.length!==1)return block('unknown-confirmation');
          if(original(heads[0].innerText)!=='Tip'||!/^Submit[?？]$/.test(original(prompts[0].innerText))||
              ok[0].tagName!=='A'||cancel[0].tagName!=='A'||original(ok[0].innerText)!=='Submit'||original(cancel[0].innerText)!=='Cancel'||
              ok[0].disabled||ok[0].getAttribute('aria-disabled')==='true')return block('unexpected-provider-prompt');
          if(c.mode==='modal-probe')return {state:'confirmation-required'};
          mark.stage='confirmed';ok[0].click();return {state:'awaiting-receipt'};
        }
        if(c.mode==='confirm'){
          if(mark.stage!=='clicked'||!c.confirmText||c.confirmText.length>500)return block('unexpected-confirmation');
          const dialogs=[...document.querySelectorAll('[role=dialog],.modal,.layui-layer,.popDiv,.pop-div')].filter(e=>visible(e)&&
              [...e.querySelectorAll('p,span,div')].some(t=>visible(t)&&clean(t.innerText)===clean(c.confirmText)));
          if(dialogs.length!==1)return block('unknown-confirmation');
          const choices=[...dialogs[0].querySelectorAll('button,a,[role=button],input[type=button]')].filter(e=>visible(e)&&!e.disabled&&
            /^(?:确认提交|确定提交|确认|确定)$/.test(original(e.innerText||e.value)));
          if(choices.length!==1)return block('unknown-confirmation');
          mark.stage='confirmed';choices[0].click();return {state:'awaiting-receipt'};
        }
        return block('unsupported-action');
      })()
      """;

    private static final String COMPLETION="""
      (() => {
        const c=CONFIG,u=new URL(location.href);
        const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden'&&getComputedStyle(e).display!=='none';
        if(location.protocol!=='https:'||location.hostname!==c.host||(location.port!==''&&location.port!=='443')||location.pathname!==c.path||
           c.path!=='/mooc-ans/mooc2/work/dowork'||u.searchParams.getAll('workId').length!==1||u.searchParams.get('workId')!==c.workId)return {state:'blocked'};
        if([...document.querySelectorAll('#workpop')].some(visible))return {state:'overlay-active'};
        // Never act on a second verification dialog, OTP or CAPTCHA. Check only
        // visible structural/label indicators, never contents of input controls.
        const verify=[...document.querySelectorAll('input,button,[role=dialog],.modal,.layui-layer,.maskDiv,.popDiv,.pop-div')].filter(visible);
        for(const e of verify){
          const name=(e.getAttribute('id')||'')+' '+(e.getAttribute('name')||'')+' '+(e.getAttribute('placeholder')||'')+' '+(e.getAttribute('aria-label')||'');
          if(/captcha|verify|verification|验证码|验证|人机/i.test(name))return {state:'verification-required'};
          if(e.matches('[role=dialog],.modal,.layui-layer,.maskDiv,.popDiv,.pop-div'))return {state:'unknown-overlay'};
        }
        return {state:'clear'};
      })()
      """;

    private static final String IMAGE="""
      (() => {
        const c=CONFIG, u=new URL(location.href), key=c.question+'/'+c.text;
        if(location.protocol!=='https:'||location.hostname!==c.host||(location.port!==''&&location.port!=='443')||
           !/^(?:[a-z0-9-]+\\.)*chaoxing\\.com$/.test(c.host)||location.pathname!==c.path||c.path!=='/mooc-ans/mooc2/work/dowork'||
           u.searchParams.getAll('workId').length!==1||u.searchParams.get('workId')!==c.workId)return {state:'blocked'};
        const restore=()=>{
          const m=window.__uniOneCxFormulaPreview;
          if(!m||m.key!==key)return false;
          try{
            if(m.parent.isConnected){m.parent.insertBefore(m.img,m.next?.parentNode===m.parent?m.next:null);}
            if(m.style===null)m.img.removeAttribute('style');else m.img.setAttribute('style',m.style);
            m.overlay.remove();delete window.__uniOneCxFormulaPreview;return true;
          }catch(ignored){return false;}
        };
        if(c.mode==='restore')return {state:restore()?'restored':'blocked'};
        if(c.mode==='fit'){
          if(window.__uniOneCxFormulaPreview)return {state:'blocked'};
          const qs=[...document.querySelectorAll('.questionLi')].filter(q=>(q.id==='question'+c.question||q.getAttribute('data')===c.question));
          if(qs.length!==1)return {state:'blocked'};
          const q=qs[0],stem=q.querySelector('.qtContent')||q.querySelector('.mark_name');
          const index=Number(c.text),images=[...stem.querySelectorAll('img')];
          if(!Number.isInteger(index)||index<0||index>=images.length)return {state:'blocked'};
          const img=images[index];if(!img.complete||img.naturalWidth<=0||img.naturalHeight<=0||!img.parentNode)return {state:'blocked'};
          const overlay=document.createElement('div');
          const m={key,img,parent:img.parentNode,next:img.nextSibling,style:img.getAttribute('style'),overlay};
          const v=window.visualViewport,w=v?.width||window.innerWidth,h=v?.height||window.innerHeight;
          if(!(w>10&&h>10))return {state:'blocked'};
          overlay.style.cssText='position:fixed;z-index:2147483647;display:flex;align-items:center;justify-content:center;overflow:hidden;background:#ffffff;pointer-events:none;box-sizing:border-box;';
          overlay.style.left=(v?.offsetLeft||0)+'px';overlay.style.top=(v?.offsetTop||0)+'px';overlay.style.width=w+'px';overlay.style.height=h+'px';
          img.style.cssText='display:block!important;position:static!important;width:auto!important;height:auto!important;max-width:'+Math.floor(w*.92)+'px!important;max-height:'+Math.floor(h*.82)+'px!important;object-fit:contain!important;margin:0!important;padding:0!important;flex-shrink:1!important;';
          window.__uniOneCxFormulaPreview=m;overlay.appendChild(img);document.body.appendChild(overlay);
          return {state:'fit'};
        }
        const m=window.__uniOneCxFormulaPreview;
        if(c.mode!=='measure'||!m||m.key!==key||!m.img.complete)return {state:'blocked'};
        const r=m.img.getBoundingClientRect(),v=window.visualViewport,w=v?.width||window.innerWidth,h=v?.height||window.innerHeight,
              x=r.left-(v?.offsetLeft||0),y=r.top-(v?.offsetTop||0);
        if(!(w>0&&h>0&&r.width>1&&r.height>1&&x>=-1&&y>=-1&&x+r.width<=w+1&&y+r.height<=h+1))return {state:'blocked'};
        return {state:'image',left:Math.max(0,x),top:Math.max(0,y),width:r.width,height:r.height,viewWidth:w,viewHeight:h};
      })()
      """;

    private static final String LIST="""
      (() => {
        const c=CONFIG,tidy=s=>(s||'').replace(/\\s+/g,''),visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden'&&getComputedStyle(e).display!=='none';
        if(location.protocol!=='https:'||location.hostname!==c.host||!/^(?:[a-z0-9-]+\\.)*chaoxing\\.com$/.test(c.host)||
           (location.port!==''&&location.port!=='443')||location.pathname!==c.path||c.path!=="/mooc2/work/list"||!/^\\d{1,24}$/.test(c.workId)||!tidy(c.title))return {state:'unknown'};
        const rows=[...document.querySelectorAll('li')].filter(e=>visible(e)&&e.querySelector('.work-icon')).filter(e=>{
          const title=e.querySelector('.overHidden2');if(!visible(title)||tidy(title.innerText)!==tidy(c.title))return false;
          try{const href=new URL(e.getAttribute('data')||'',location.href);return href.protocol==='https:'&&(href.port===''||href.port==='443')&&!href.username&&!href.password&&
            /^(?:[a-z0-9-]+\\.)*chaoxing\\.com$/.test(href.hostname)&&href.pathname==='/mooc-ans/mooc2/work/task'&&href.searchParams.getAll('workId').length===1&&href.searchParams.get('workId')===c.workId;}catch(ignored){return false;}
        });
        if(rows.length!==1)return {state:'unknown'};
        const status=rows[0].querySelector('.status');
        const value=visible(status)?tidy(status.innerText):'';
        const t=rows[0].querySelector('.time'),raw=visible(t)?(t.innerText||'').trim():'';
        const dates=raw.match(/20[0-9]{2}[-/.][0-9]{2}[-/.][0-9]{2} [0-9]{2}:[0-9]{2}/g);
        const deadline=dates&&(dates.length===2||/截止|结束|\\b(?:Deadline|Due|End time)\\b/i.test(raw))?dates[dates.length-1].replace(/[/.]/g,'-'):'';
        if(/^(?:未交|未提交|待完成|未完成|TobeSubmitted)$/i.test(value))return {state:'not-submitted',status:value,matched:true,deadline,route:new URL(rows[0].getAttribute('data'),location.href).href};
        if(/^(?:已交|已提交|待批阅|已批阅|已完成|Submitted|TobeReviewed|Reviewed|Completed|Tobemarked)$/i.test(value))return {state:'submitted',status:value,matched:true,deadline,route:new URL(rows[0].getAttribute('data'),location.href).href};
        return {state:'unknown',matched:true,deadline};
      })()
      """;
}