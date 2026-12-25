package org.unione.app;

final class PageScripts {
    static String forPage(String kind) {
        String body = switch (kind) {
            case "schoolCourses" -> """
                    const rows = [...document.querySelectorAll('a[href]')].map(a => {
                        const match = a.pathname.match(/^[/]course[/]([0-9]+)[/]content$/);
                        return match ? {id: match[1], title: text(a) || a.title, url: a.href} : null;
                    }).filter(r => r && r.title);
                    return listing(rows, /暂无课程|没有任何课程|没有找到课程/, more());
                    """;
            case "schoolWork" -> """
                    const entries = [...document.querySelectorAll('.homework-section .list-item')];
                    const rows = entries.map(e => {
                        const title = text(e.querySelector('.shorten-title'));
                        const status = text(e.children[2]?.querySelector('.detail'));
                        const time = text(e.querySelector('activity-time-status'));
                        const dates = time.match(/[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}/g);
                        const link=safeDetail(e);
                        return title ? {title,status,date:dates?.length===2?dates[1]:'',...(link&&{detailUrl:link})} : null;
                    }).filter(Boolean);
                    return listing(rows, /暂无作业|没有任何作业|没有找到作业/, entries.length !== rows.length || more());
                    """;
            case "schoolNotices" -> """
                    const entries = [...document.querySelectorAll('.bulletin-list-container .bulletin')];
                    const rows = entries.map(e => {
                        const title = text(e.querySelector('.bulletin-title [ng-bind="bulletin.title"]'));
                        const course = text(e.querySelector('.course-name-label [ng-bind]'));
                        const created = text(e.querySelector('[ng-bind*="created_at"]'));
                        return title ? {id: [course,created,title].join('/'), title, ...(course && {course})} : null;
                    }).filter(Boolean);
                    return listing(rows, /没有符合条件的搜索结果|暂无公告/,
                        entries.length !== rows.length || more());
                    """;
            case "cxHome" -> "return frame('frame_content');";
            case "cxCourses" -> """
                    const rows = [...document.querySelectorAll('#courseList [id^="course_"]')].map(e => {
                        const a = e.querySelector('h3 a[href],h4 a[href],a[title][href]');
                        return a && (text(a) || a.title) ? {id: e.id, title: text(a) || a.title, url: a.href, termEvidence: text(e)} : null;
                    }).filter(Boolean);
                    return listing(rows, /暂无课程|暂无学习的课程/, more());
                    """;
            case "cxCourse" -> """
                    const result = frame('frame_content-hd');
                    if (result) return result;
                    const activity = document.querySelector('a[title="任务"]');
                    if (activity && !window.uniOneOpenedActivities) {
                        window.uniOneOpenedActivities = true;
                        activity.click();
                    }
                    return null;
                    """;
            case "cxWorkFrame" -> """
                    const result = frame('frame_content-zy');
                    if (result) return result;
                    const work = document.querySelector('a[title="作业"]');
                    if (work && !window.uniOneOpenedWork) {
                        window.uniOneOpenedWork = true;
                        work.click();
                    }
                    return null;
                    """;
            case "cxWork" -> """
                    const entries = [...document.querySelectorAll('li')].filter(e => e.querySelector('.work-icon'));
                    const rows = entries.map(e => {
                        const title = text(e.querySelector('.overHidden2'));
                        const status = text(e.querySelector('.status'));
                        const time = text(e.querySelector('.time'));
                                                const source = e.getAttribute('data');
                        let id = title;
                        try {
                            if (source) id = new URL(source, location.href).searchParams.get('workId') || title;
                        } catch (ignored) {}
                                                const dates = time.match(/[0-9]{4}[-./][0-9]{2}[-./][0-9]{2} [0-9]{2}:[0-9]{2}/g);
                        const date = dates && (dates.length === 2 || /截止|结束|deadline|due|end time/i.test(time))
                            ? dates[dates.length - 1].replace(/[./]/g, '-') : '';
                        const link=safeDetail(e);return title ? {id,title,status,date,...(link&&{detailUrl:link})} : null;
                    }).filter(Boolean);
                    const workResult=listing(rows, /(?:暂无|没有)(?:任何|相关|新的)?作业|还未发布作业|No assignment(?:s)?|No homework/i, entries.length !== rows.length || more());
                    if(workResult && entries.length!==rows.length)workResult.incomplete=true;
                    return workResult;
                    """;
            case "cxNotices" -> """
                    const rows = [...document.querySelectorAll('li')].filter(e => e.querySelector('.noticeId')).map(e => ({
                        id: e.querySelector('.noticeId')?.value || text(e.querySelector('.overHidden2')),
                        title: text(e.querySelector('.overHidden2'))
                    })).filter(e => e.title);
                    if (rows.length || /(?:暂无|没有)(?:任何|相关|新的|进行中的|已结束的)?(?:任务|活动|通知)|还未发布(?:任务|活动|通知)|No (?:active |past |ongoing |ended )?(?:tasks?|activity|activities|notices?)/i.test(text(document.body))) return {rows, partial: more()};


                    return null;
                    """;
            default -> "return null;";
        };
        return """
                (() => {
                    const text = e => (e?.innerText || '').trim();
                    const safeDetail=entry=>{
                        for(const a of entry.querySelectorAll("a[href]")){
                            try{const u=new URL(a.href,location.href);
                                if(u.protocol!=="https:"||u.origin!==location.origin||u.username||u.password||u.pathname===location.pathname)continue;
                                if(!/homework|assignment|\\/work\\//i.test(u.pathname))continue;
                                if([...u.searchParams.entries()].some(([k,v])=>!/^(id|workId|homeworkId|assignmentId|courseId|courseid)$/i.test(k)||!/^\\d+$/.test(v)))continue;
                                u.hash="";return u.href;
                            }catch(ignored){}
                        }
                        return "";
                    };
                    const unique = rows => [...new Map(rows.map(r => [r.id || r.title,r])).values()];
                    const more = () => [...document.querySelectorAll('a,button')].some(e =>
                        /^(下一页|加载更多|查看更多)$/.test(text(e)) && e.getClientRects().length &&
                        !e.disabled && e.getAttribute('aria-disabled') !== 'true' &&
                        !e.closest('.disabled,[disabled]'));
                    const listing = (rows, empty, partial) =>
                        rows.length ? {rows: unique(rows), partial} :
                        empty.test(text(document.body)) ? {rows: [], partial} : null;
                    const frame = id => {
                        const e = document.getElementById(id);
                        return e && e.src && e.src.startsWith('https://') ? {url:e.src} : null;
                    };
                    const result = (() => {
                """ + body + """
                    })();
                    if(result?.partial && result.rows?.length){
                        const next=[...document.querySelectorAll('a[href]')].find(a=>
                            /^(下一页|Next)$/i.test(text(a)) && a.getClientRects().length &&
                            !a.closest('.disabled,[disabled],[aria-disabled=true]') &&
                            a.origin===location.origin && a.pathname===location.pathname &&
                            a.search && a.search!==location.search);
                        if(next) result.nextPage=next.href;
                    }
                    return result;
                })()
                """;
    }
}










