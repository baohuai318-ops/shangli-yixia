package org.unione.app;

import java.util.Set;

/**
 * Read-only homework review. Selectors informed by GPL-3.0
 * BigSilverFish/usst-jwgl-client ChaoXingQuestionParser.kt and
 * ChaoXingCourseDetailClient.kt. This extractor does not click, edit, submit
 * or infer a grade from question maximum scores.
 */
final class CxReviewScripts {
    private CxReviewScripts(){}
    static final Set<String> PATHS=Set.of("/mooc-ans/mooc2/work/task","/mooc-ans/mooc2/work/dowork",
            "/mooc-ans/mooc2/work/view","/mooc2/work/view",
            "/mooc-ans/work/phone/selectWorkQuestion","/mooc-ans/work/phone/selectWorkQuestionYiPiYue");
    static boolean allowedPath(String path){return path!=null&&PATHS.contains(path);}
    private static String quote(String value){
        StringBuilder out=new StringBuilder("\"");
        for(char c:(value==null?"":value).toCharArray())switch(c){
            case '"' -> out.append("\\\"");case '\\' -> out.append("\\\\");
            default -> {if(c<32||c>126)out.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)c));else out.append(c);}
        }
        return out.append('"').toString();
    }
    static String inspect(String title,String identity,String host,String path,String listState,String listStatus){
        String config="{\"title\":"+quote(title)+",\"workId\":"+quote(CxSubmitScripts.numericId(identity))+
            ",\"host\":"+quote(host)+",\"path\":"+quote(path)+",\"state\":"+quote(listState)+",\"status\":"+quote(listStatus)+"}";
        return SCRIPT.replace("CONFIG",config);
    }
    private static final String SCRIPT="""
      (() => {
        const c=CONFIG,visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden',
          text=e=>String(e?.innerText||'').replace(/\\u200b/g,'').trim(),
          tidy=s=>String(s||'').replace(/\\s+/g,''),clean=s=>String(s||'').replace(/\\r\\n?/g,'\\n').trim();
        const u=new URL(location.href),paths=['/mooc-ans/mooc2/work/task','/mooc-ans/mooc2/work/dowork','/mooc-ans/mooc2/work/view','/mooc2/work/view','/mooc-ans/work/phone/selectWorkQuestion','/mooc-ans/work/phone/selectWorkQuestionYiPiYue'];
        const allowed=x=>x.protocol==='https:'&&x.hostname===c.host&&/^(?:[a-z0-9-]+\\.)*chaoxing\\.com$/.test(x.hostname)&&
          (x.port===''||x.port==='443')&&!x.username&&!x.password&&!x.hash&&paths.includes(x.pathname)&&
          x.searchParams.getAll('workId').length===1&&x.searchParams.get('workId')===c.workId&&x.searchParams.getAll('workid').length===0;
        if(!allowed(u)||u.pathname!==c.path||!/^\\d{1,24}$/.test(c.workId)||!tidy(c.title)||c.title.length>300)return {state:'blocked'};
        if(document.readyState!=='complete')return {state:'waiting'};
        const titles=[...document.querySelectorAll('h1,h2,h3,h4,[class*=title],[class*=Title]')].filter(e=>visible(e)&&tidy(text(e))===tidy(c.title));
        if(!titles.length&&tidy(document.title)!==tidy(c.title))return {state:'waiting'};
        const pending=/待批|未批|TobeReviewed|Tobemarked|Pending/i.test(c.status);
        const graded=c.state==='submitted'&&!pending&&/已批|已完成|Reviewed|Completed|Graded/i.test(c.status);
        const submitted=c.state==='submitted';
        const cleanComment=value=>{
          value=clean(value).replace(/^(?:教师评语|教师批语|作业评语|评语|批语|Teacher feedback|Teacher comment|Feedback|Comments?)[：:\\s]*/i,'');
          return !value||/^(?:暂无评语|暂无批语|无评语|暂无|未批阅|No comments?|No feedback|--|-)$/i.test(value)||value.length>8000?'':value;
        };
        const commentOf=(scope,global=false)=>{
          const nodes=[...scope.querySelectorAll('.pingyu,.teach-comment,.teacherComment,.remark,.comment,.grayDiv')].filter(visible);
          const values=[];
          for(const e of nodes){
            if(global&&rows.some(q=>q===e||q.contains(e)))continue;
            const raw=text(e),known=e.matches('.pingyu,.teach-comment,.teacherComment')||/^(?:教师评语|教师批语|作业评语|评语|批语|Teacher feedback|Teacher comment|Feedback|Comments?)[：:]/i.test(raw);
            if(!known)continue;const v=cleanComment(raw);if(v&&!values.includes(v))values.push(v);
          }
          return values.slice(0,5).join('\\n');
        };
        const exactScore=value=>{
          const m=clean(value).match(/^(?:本次得分|作业得分|总得分|得分|成绩|Score|Grade)[：:\\s]*([0-9]{1,5}(?:\\.[0-9]{1,3})?)(?:\\s*分)?(?:\\s*\\/\\s*([0-9]{1,5}(?:\\.[0-9]{1,3})?))?$/i);
          if(!m)return '';if(m[2]&&Number(m[1])>Number(m[2]))return '';return m[1]+(m[2]?'/'+m[2]:'');
        };
        const digits=s=>/^[0-9]{1,5}(?:\\.[0-9]{1,3})?$/.test(s)?s:'';
        const allCandidates=[...document.querySelectorAll('.questionLi,.singleQuesId,.questionBlock,.TiMu')];
        const direct=[...document.querySelectorAll('.questionLi')];
        const candidates=direct.length?direct:allCandidates;
        const counts=[];
        for(const h of [...document.querySelectorAll('.infoHead'),...document.querySelectorAll('.questionCount,.question-count,.questionNum,.question-num,.questionIndex,.question-index')].filter(visible)){
          const t=text(h);
          for(const pattern of [/Number of questions\\s*[:：]\\s*(\\d+)/ig,/(?:题目数量|题目总数|试题总数|题目数|题数|总题数)\\s*[:：]\\s*(\\d+)/g,/共\\s*(\\d+)\\s*(?:道)?\\s*题/g,/第\\s*\\d+\\s*[／/]\\s*(\\d+)\\s*题/g])
            for(const m of t.matchAll(pattern))counts.push(Number(m[1]));
        }
        for(const h of [...document.querySelectorAll('p,span,div')].filter(visible)){
          if(candidates.some(q=>q===h||q.contains?.(h)))continue;
          const m=text(h).match(/^(?:第\\s*\\d+\\s*[／/]\\s*(\\d+)\\s*题|共\\s*(\\d+)\\s*(?:道)?\\s*题)$/);
          if(m)counts.push(Number(m[1]||m[2]));
        }
        const distinct=[...new Set(counts)],expected=distinct.length===1?distinct[0]:0;
        const allRows=candidates.filter(e=>!candidates.some(x=>x!==e&&e.contains(x)));
        // For review only, a page may keep all question panels in the DOM and hide
        // inactive ones. Read those only when the explicit count matches.
        const hiddenVerified=expected>0&&expected===allRows.length;
        const rows=hiddenVerified?allRows:allRows.filter(visible);
        const rowText=e=>clean(e?.innerText||e?.textContent||'');
        if(rows.length>80)return {state:'too-many'};
        let overall='',scoreAmbiguous=false;
        if(submitted&&!pending){
          const scores=[];
          for(const e of document.querySelectorAll('.score,.result_number,.last_number,.score_num,.numspan,.grade,[class*=totalScore]')){
            if(!visible(e)||rows.some(q=>q.contains(e)))continue;
            const raw=text(e);
            // Numeric-only totals from dedicated score classes only after
            // official graded-list status; generic .numspan could be max points.
            const value=exactScore(raw)||(graded&&e.matches('.score,.result_number,.last_number,.score_num,.grade')?digits(raw):'');
            if(value&&!scores.includes(value))scores.push(value);
          }
          for(const e of document.querySelectorAll('p,span,h3,h4')){
            if(!visible(e)||rows.some(q=>q.contains(e)))continue;
            const value=exactScore(text(e));if(value&&!scores.includes(value))scores.push(value);
          }
          if(scores.length===1)overall=scores[0];else scoreAmbiguous=scores.length>1;
        }
        const questions=[],seen=new Set();let existing=false,limited=distinct.length>1||expected>0&&expected!==rows.length,total=0;
        for(const q of rows){
          let stem=null,prompt='';
          for(const sel of ['.qtContent','.stemDiv .Picdiv','.Picdiv','.stemDiv','.questionContent','.stem_title','.subject_title','.stem','.mark_title','.Zy_TItle','.mark_name','.workTextWrap']){
            const node=[...q.querySelectorAll(sel)].find(e=>hiddenVerified||visible(e));
            if(!node)continue;
            if(node.querySelector('.answerBg,.mark_letter,.stuAnswerContent,.myAnswer,.rightAnswer,.correctAnswer,textarea,input,button'))continue;
            const value=rowText(node).slice(0,16000);
            if(tidy(value)===tidy(c.title)||(!value&&!node.querySelectorAll('img').length))continue;
            stem=node;prompt=value;break;
          }
          if(!stem){limited=true;continue;}
          const images=stem.querySelectorAll('img').length;
          if(!prompt&&!images){limited=true;continue;}
          const qid=(q.getAttribute('data')||q.id||'').replace(/^question/,'');if(qid&&seen.has(qid)){limited=true;continue;}if(qid)seen.add(qid);
          const kind=rowText(q.querySelector('.colorShallow,.question-type,.stemGray')).slice(0,80);
          const opts=[...q.querySelectorAll('.answerBg,ul.mark_letter > li,ul.qtDetail > li,.options li')].filter(e=>hiddenVerified||visible(e));
          const options=[],letters=new Set();
          for(const e of opts.filter(e=>!opts.some(x=>x!==e&&x.contains(e)))){
            const letter=rowText(e.querySelector('.num_option,.letter,.option_num'))||rowText(e).match(/^([A-J])[.、\\s]/)?.[1]||'';
            const answer=e.querySelector('.answer_p,.option_content,.text');
            const content=answer?rowText(answer):rowText(e).replace(/^[A-J][.、\\s]+/,'');
            if(/^[A-J]$/.test(letter)&&content&&!letters.has(letter)&&content.length<=4000){letters.add(letter);options.push({letter,text:content});}
          }
          let myAnswer='';
          const ansNodes=[...q.querySelectorAll('.stuAnswerContent,.stuAnswer,.studentAnswer,.myAnswer,.my-answer')].filter(visible);
          const answers=[...new Set(ansNodes.map(text).filter(Boolean).map(v=>v.replace(/^(?:我的答案|我的作答|学生答案|Your answer|My answer)[：:\\s]*/i,'').split(/(?:正确答案|标准答案|参考答案|答案解析|教师评语)[：:]/)[0].trim()).filter(Boolean))];
          if(answers.length===1){existing=true;myAnswer=answers[0].slice(0,16000);}else if(answers.length>1){existing=true;limited=true;}
          if(!submitted&&!myAnswer){
            const liveInputs=[...q.querySelectorAll('textarea,input[type=text],[contenteditable=true]')].filter(visible);
            const entries=liveInputs.map(e=>e.value===undefined?text(e):String(e.value||'').trim()).filter(Boolean);
            if(entries.length){existing=true;myAnswer=entries.join('\\n').slice(0,16000);}
          }
          let score='';
          if(submitted&&!pending){const scores=[...new Set([...q.querySelectorAll('.score,.mark_score,.stuScore,p,span')].filter(visible).map(e=>exactScore(text(e))).filter(Boolean))];if(scores.length===1)score=scores[0];}
          const feedback=submitted&&!pending?commentOf(q):'';
          total+=prompt.length+myAnswer.length+feedback.length+options.reduce((n,o)=>n+o.text.length,0);
          if(total>120000){limited=true;break;}
          questions.push({kind,prompt,images,options,myAnswer,score,feedback});
        }
        const feedback=submitted&&!pending?commentOf(document,true):'';
        const rawDraft=[...document.querySelectorAll('.GrayWord,.status,.work-status,.infoHead')].filter(visible).map(text)
          .some(t=>/^(?:草稿|已暂存|草稿已保存|草稿已暂存|未提交草稿|Draft|Saved draft|Uncommitted)$/i.test(t));
        const draft=c.state==='draft'||(!submitted&&rawDraft);
        const controls=[...document.querySelectorAll('button,a,[role=button],input[type=button]')].filter(e=>visible(e)&&!e.disabled&&e.getAttribute('aria-disabled')!=='true');
        const explicitAction=submitted&&!graded&&controls.some(e=>/^(?:撤回提交|撤回作业|重新提交|Withdraw submission|Resubmit)$/i.test(clean(text(e)||e.value)));
        if(!questions.length&&!overall&&!feedback){
          // Only follow a link explicitly shown for THIS work; never synthesize
          // a report URL or click a control with unknown side effects.
          const links=controls.filter(e=>e.tagName==='A'&&/^(?:查看作业|查看答卷|查看详情|查看批阅|查看答案|View|Review|View submission)$/i.test(text(e))).map(e=>{
            try{const link=new URL(e.getAttribute('href')||'',u);return allowed(link)&&link.href!==u.href?link.href:'';}catch(ignored){return '';}
          }).filter(Boolean);
          const unique=[...new Set(links)];
          if(unique.length===1)return {state:'link',url:unique[0]};
          if(!draft&&!existing&&!explicitAction)return {state:'waiting'};
        }
        return {state:'ready',questions,totalQuestions:expected,score:overall,scoreAmbiguous,feedback,draft,existing,limited:limited||expected>0&&questions.length!==expected,explicitAction};
      })()
      """;
}