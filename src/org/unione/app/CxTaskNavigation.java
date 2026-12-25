package org.unione.app;

import org.json.JSONObject;

/** Navigates only the visible, already-authorized course/assignment UI. */
final class CxTaskNavigation {
    private CxTaskNavigation() {}

    /**
     * Run only after loading the exact current-term course origin saved by sync.
     * Returns an action state (not any URL, DOM HTML, credentials, or query values).
     */
    static String step(String title, String itemId) {
        String stableId = itemId == null ? "" : itemId;
        int index = stableId.lastIndexOf("/work/");
        if (index >= 0) stableId = stableId.substring(index + 6);
        if (!stableId.matches("[0-9]+")) stableId = "";
        return """
            (() => {
              const expected=TITLE, expectedId=ITEM_ID;
              const tidy=s=>(s||'').replace(/\\s+/g,'');
              if(!tidy(expected))return {state:'invalid-task'};
              const official=u=>u.protocol==='https:'&&!u.username&&!u.password&&
                (u.hostname==='chaoxing.com'||u.hostname.endsWith('.chaoxing.com'));
              if(!official(new URL(location.href)))return {state:'blocked-origin'};
              const visible=e=>!!e&&e.getClientRects().length>0&&
                getComputedStyle(e).visibility!=='hidden'&&getComputedStyle(e).display!=='none';
              const rows=[...document.querySelectorAll('li')].filter(e=>visible(e)&&e.querySelector('.work-icon'));
              if(rows.length){
                const matches=rows.filter(e=>{
                  const t=e.querySelector('.overHidden2');
                  if(!visible(t)||tidy(t.innerText)!==tidy(expected))return false;
                  if(!expectedId)return true;
                  try{
                    const raw=e.getAttribute('data');
                    return !!raw&&new URL(raw,location.href).searchParams.get('workId')===expectedId;
                  }catch(ignored){return false;}
                });
                if(matches.length!==1)return {state:matches.length?'ambiguous-task':'task-not-found'};
                if(window.uniOneCxTaskOpened)return {state:'wait'};
                const row=matches[0], title=row.querySelector('.overHidden2');
                // The verified Learning通 work list exposes the actual homework href
                // on the visible task row. Follow that existing authorized GET
                // if it matches the observed provider route and exact work identity.
                try{
                  const raw=row.getAttribute('data');
                  if(raw&&expectedId){const u=new URL(raw,location.href);
                    if(official(u)&&(!u.port||u.port==='443')&&u.pathname==='/mooc-ans/mooc2/work/task'&&u.searchParams.getAll('workId').length===1&&u.searchParams.get('workId')===expectedId){
                      window.uniOneCxTaskOpened=true;location.assign(u.href);return {state:'opened-task'};
                    }
                  }
                }catch(ignored){}
                const link=title.closest('a[href]');
                if(link){
                  try{
                    const raw=(link.getAttribute('href')||'').trim();
                    if(raw&&!raw.startsWith('#')&&!/^javascript:\\s*void\\s*\\(0\\);?$/i.test(raw)){
                      const target=new URL(link.href,location.href);
                      if(!official(target))return {state:'blocked-link'};
                    }
                    if(link.target==='_blank')link.target='_self';
                  }catch(ignored){return {state:'blocked-link'};}
                }
                // Use the title's ordinary user-facing click; never invoke JS handlers directly.
                window.uniOneCxTaskOpened=true;
                title.click();
                return {state:'opened-task'};
              }
              if(location.pathname==='/mooc2-ans/mycourse/stu'){
                const frame=document.getElementById('frame_content-zy');
                if(visible(frame)){
                  try{
                    const target=new URL(frame.getAttribute('src')||'',location.href);
                    if(!frame.getAttribute('src')||target.href===location.href)return {state:'wait'};
                    if(!official(target))return {state:'blocked-frame'};
                    if(window.uniOneCxFrameOpened)return {state:'wait'};
                    window.uniOneCxFrameOpened=true;
                    location.assign(target.href);
                    return {state:'opened-list'};
                  }catch(ignored){return {state:'blocked-frame'};}
                }
                const tab=[...document.querySelectorAll('a[title="作业"]')].filter(visible);
                if(tab.length===1&&!window.uniOneCxWorkTabOpened){
                  window.uniOneCxWorkTabOpened=true;
                  tab[0].click();
                  return {state:'opened-tab'};
                }
                return {state:tab.length>1?'ambiguous-tab':'wait'};
              }
              return {state:'wait'};
            })()
            """.replace("ITEM_ID",JSONObject.quote(stableId))
                    .replace("TITLE",JSONObject.quote(title==null?"":title));
    }
}
