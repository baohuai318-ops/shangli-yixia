package org.unione.app;

final class RegistrarTables {
    static final String QUERY = """
        (() => {
            const pages = [document];
            for (const frame of document.querySelectorAll('iframe')) {
                if (frame.getClientRects().length && frame.contentDocument) pages.push(frame.contentDocument);
            }
            for (const page of pages) {
                const search = [...page.querySelectorAll('button,input[type=button],input[type=submit],a')]
                    .find(e => e.getClientRects().length && !e.disabled &&
                        ['查询','搜索'].includes((e.innerText || e.value || e.getAttribute('title') || '').replace(/\\s/g,'')));
                if (search) { search.click(); return true; }
            }
            return false;
        })()
        """;
    static final String SCRIPT = """
        (() => {
            try { const wanted = ''; const docs = [document];
            for (const frame of document.querySelectorAll('iframe')) {
                if (frame.getClientRects().length && frame.contentDocument) docs.push(frame.contentDocument);
            }
            const text = element => (element?.textContent || '').trim();
            const position = (heads, names) => heads.findIndex(label => names.includes(label));
            for (const doc of docs) {
                const named=[...doc.querySelectorAll("label,span,dt,th,div")].filter(e=>e.getClientRects().length&&e.childElementCount===0).map(e=>(e.textContent||"").trim()).map(t=>t.match(/^(?:学生姓名|姓名)[：:]\\s*([一-龥·]{2,8})$/)).filter(Boolean).map(m=>m[1]);const studentName=[...new Set(named)].length===1?named[0]:"";
                const list = doc.getElementById('kblist_table');
                if (list && (!wanted || wanted==='schedule')) {
                    const rows = [];
                    let day = '';
                    const term = text(list.querySelector('.timetable_title .pull-left')).split('：')[0];
                    for (const tr of list.rows) {
                        const week = text(tr.querySelector('span.week'));
                        if (week) day = week;
                        const period = text(tr.querySelector('.festival'));
                        for (const course of tr.querySelectorAll('.timetable_con')) {
                            const name = text(course.querySelector('.title')).replace(/[★○◆◇●]/g,'').trim();
                            const weeks = text(course.querySelector('.glyphicon-calendar')?.closest('font'));
                            const room = text(course.querySelector('.glyphicon-map-marker')?.closest('font'));
                            if (name && day && period) rows.push({name,term,meeting:day+' 第'+period+'节 '+weeks,room});
                        }
                    }
                    if (rows.length) return {kind:'schedule',rows,complete:true,term,studentName}; 
                    if(term && /暂无课程|暂无课表|没有课程|没有课表|本学期无课程/.test(text(list)))return {kind:'schedule',rows:[],empty:true,complete:true,term,studentName};
                }
                const plan = [];
                for (const table of doc.querySelectorAll('table')) {
                    const header = table.querySelector('th')?.closest('tr');
                    if (!header) continue;
                    const heads = [...header.cells].map(cell => cell.textContent.replace(/\\s/g, ''));
                    const name = position(heads, ['课程名称','课程名','考试科目']);
                    const code = position(heads, ['课程代码','课程号']);
                    const study = heads.includes('修读状态');
                    const grade = study ? -1 : position(heads, ['成绩','总评成绩','最终成绩','课程成绩','总成绩']);
                    const time = position(heads, ['考试时间','考试日期及时间','考试起止时间','考试日期','考试时间段','考试日期时间']);
                    const term = position(heads, ['学期','学年学期','开课学期','修读学期','考试学期']);
                    const year = position(heads, ['学年','开课学年','成绩学年']);
                    const credit = position(heads, ['学分']);
                    const gpa = position(heads, ['绩点','课程绩点']);
                    const examNature = position(heads, ['考试性质','成绩性质']);
                    const room = position(heads, ['考试地点','考场','考试教室','上课地点','教室']);
                    const meeting = position(heads, ['上课时间','教学安排','周次节次','星期节次']);
                    const requirement = position(heads, ['课程性质','课程类别','课程模块']);
                    if (name < 0 || (study && credit<0) || (!study && grade < 0 && time < 0 && meeting < 0 && (requirement < 0 || credit < 0))) continue;
                    const kind = time >= 0 ? 'exams' : grade >= 0 ? 'grades' : meeting >= 0 ? 'schedule' : 'plan';
                    if(wanted && kind!==wanted)continue;
                    const grid = table.closest('.ui-jqgrid');
                    const results = grid?.querySelector('table.ui-jqgrid-btable') || (table.matches('.ui-jqgrid-htable') && doc.querySelector('table.ui-jqgrid-btable')) || table;
                    const rows = [];
                    for (const row of results.rows) {
                            if (row.querySelector('th') || row.cells.length !== heads.length) continue;
                            const value = i => i >= 0 ? text(row.cells[i]) : '';
                            const semester = (value(year)+' '+value(term)).trim();
                            if (!value(name) || !value(study ? credit : time>=0 ? time : grade>=0 ? grade : meeting>=0 ? meeting : requirement)) continue;
                            rows.push({name:value(name), code:value(code), grade:value(study ? heads.indexOf("成绩") : grade), time:value(time),
                                term:semester, studyStatus:value(heads.indexOf("修读状态")), module:study ? text(table.closest(".more_con")?.previousElementSibling).split("要求学分")[0].trim() : "", credit:value(credit), gpa:value(gpa), room:value(room),
                                meeting:value(meeting), requirement:value(requirement), ...(kind==='grades'?{examNature:value(examNature)}:{})});
                    }
                    if (study) plan.push(...rows);
                    else if (rows.length) {
                        const next=[...doc.querySelectorAll("a,button,.ui-pg-button")].some(e=>e.getClientRects().length&&!e.disabled&&!e.closest(".ui-state-disabled,.disabled,[aria-disabled=true]")&&(/^(下一页|Next)$/i.test(text(e))||/next_/i.test(e.id||"")));
                        return {kind,rows,complete:!next,studentName};
                    }
                }
                if (plan.length && (!wanted || wanted==='plan')) {
                    const modules=[];
                    for(const title of doc.querySelectorAll('.treeview .title')){
                        const line=title.textContent.replace(/\\s+/g,'');
                        const m=line.match(/^(.+?)要求学分[:：]([0-9.]+)获得学分[:：]([0-9.]+)未获得学分[:：]([0-9.]+)/);
                        if(!m) continue;
                        let depth=0;
                        for(let p=title.parentElement;p;p=p.parentElement) if(p.tagName==='LI') depth++;
                        modules.push({title:m[1],required:+m[2],earned:+m[3],left:+m[4],depth});
                    }
                    return {kind:'plan',rows:plan,modules,studentName};
                }
            }
            return null; }catch(e){return null}
        })()
        """;
    static String scriptFor(String kind){return SCRIPT.replace("const wanted = ", "const wanted = "+(char)34+kind+(char)34+" || ");}
    static String navigation(String category) {
        String captions = switch (category) {
            case "schedule" -> "['学生课表查询','个人课表查询','我的课表']";
            case "exams" -> "['考试信息查询','学生考试查询','考试安排查询']";
            case "grades" -> "['学生成绩查询','成绩查询','我的成绩']";
            case "plan" -> "['学生学业情况查询']";
            default -> "[]";
        };
        return """
            (() => {
                const captions = %s;
                const links = [...document.querySelectorAll('a,button,[role=menuitem]')];
                const visible = e => e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden';
                const name = e => (e.innerText || '').trim();
                const target = links.find(e => captions.includes(e.textContent.replace(/\\s/g,'')));
                if (target) { target.target='_self'; target.click(); return 'opened'; }
                const menu = [...document.querySelectorAll('a,button,span,div')].find(e => visible(e) && name(e)==='功能菜单');
                if (menu && !window.uniOneMenu) {
                    window.uniOneMenu = true;
                    menu.click();
                    return 'expanded';
                }
                const group = links.find(e => visible(e) && name(e) === '信息查询');
                if (group && !window.uniOneExpandedQueries) {
                    window.uniOneExpandedQueries = true;
                    group.click();
                    return 'expanded';
                }
                return 'unavailable';
            })()
            """.formatted(captions);
    }
}
