package org.unione.app;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.Map;

/**
 * First-party, read-only homework-list GET observed in the authorized school page.
 * No other route, account data, or write operation is provided by this helper.
 */
final class SchoolHomeworkApi {
    static final int PAGE_SIZE=20, MAX_PAGES=5;
    private static final String HOST="1906.usst.edu.cn";
    private static final String CONDITIONS="{\"itemsSortBy\":{\"predicate\":\"module\",\"reverse\":false}}";
    private SchoolHomeworkApi(){}

    static String courseId(String homeworkUrl){
        try{
            URI u=URI.create(homeworkUrl);
            if(!school(u)||u.getRawQuery()!=null||u.getRawFragment()!=null)return "";
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("/course/([0-9]+)/homework/?").matcher(u.getRawPath());
            return m.matches()?m.group(1):"";
        }catch(RuntimeException invalid){return "";}
    }
    private static boolean school(URI u){return "https".equals(u.getScheme())&&HOST.equalsIgnoreCase(u.getHost())&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443);}
    private static String encode(String value){try{return URLEncoder.encode(value,"UTF-8");}catch(UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
    private static String decode(String value){try{return URLDecoder.decode(value,"UTF-8");}catch(UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}

    /** Null means the saved course URL or requested page is outside the observed route. */
    static String requestUrl(String homeworkUrl,int page){
        String id=courseId(homeworkUrl);if(id.isEmpty()||page<1||page>MAX_PAGES)return null;
        return "https://"+HOST+"/api/courses/"+id+"/homework-activities?conditions="+encode(CONDITIONS)+"&page="+page+"&page_size="+PAGE_SIZE+"&reloadPage=false";
    }

    /** Accept only the exact observed request shape, allowing query order/encoding differences. */
    static boolean validResponseUrl(String homeworkUrl,int page,String responseUrl){
        String id=courseId(homeworkUrl);if(id.isEmpty()||page<1||page>MAX_PAGES)return false;
        try{
            URI u=URI.create(responseUrl);
            if(!school(u)||u.getRawFragment()!=null||!("/api/courses/"+id+"/homework-activities").equals(u.getRawPath())||u.getRawQuery()==null)return false;
            Map<String,String> params=new HashMap<>();
            for(String pair:u.getRawQuery().split("&",-1)){
                int at=pair.indexOf('=');if(at<=0)return false;
                String key=decode(pair.substring(0,at)),value=decode(pair.substring(at+1));if(params.put(key,value)!=null)return false;
            }
            return params.size()==4&&CONDITIONS.equals(params.get("conditions"))&&String.valueOf(page).equals(params.get("page"))
                    &&String.valueOf(PAGE_SIZE).equals(params.get("page_size"))&&"false".equals(params.get("reloadPage"));
        }catch(RuntimeException invalid){return false;}
    }

    /**
     * Evaluate only on the authorized API response document. Returns no raw JSON,
     * IDs other than the pre-verified course ID, credentials, or link parameters.
     * `partial` describes page integrity/cap; `complete` means a clean single-page
     * list. For multi-page lists, the caller must aggregate all clean pages and
     * reject titles duplicated across pages before declaring the course complete.
     */
    static String readScript(String homeworkUrl,int page){
        String id=courseId(homeworkUrl);if(id.isEmpty()||page<1||page>MAX_PAGES)return "({state:'blocked'})";
        return """
            (()=>{
              const expectedPage=EXPECTED_PAGE, pageSize=EXPECTED_SIZE, pageCap=EXPECTED_CAP;
              const u=new URL(location.href);
              if(u.protocol!=='https:'||u.hostname!=='1906.usst.edu.cn'||u.username||u.password||(u.port&&u.port!=='443')||u.hash||u.pathname!=='/api/courses/EXPECTED_COURSE/homework-activities')return {state:'blocked'};
              const wanted={conditions:'{"itemsSortBy":{"predicate":"module","reverse":false}}',page:String(expectedPage),page_size:String(pageSize),reloadPage:'false'};
              if([...u.searchParams.keys()].length!==4||Object.keys(wanted).some(k=>u.searchParams.getAll(k).length!==1||u.searchParams.get(k)!==wanted[k]))return {state:'blocked'};
              const body=document.body?.innerText;if(typeof body!=='string'||!body.trim()||body.length>2000000)return {state:'wait'};
              let data;try{data=JSON.parse(body);}catch(e){return {state:'wait'};}
              if(!data||!Array.isArray(data.homework_activities))return {state:'invalid'};
              const page=data.page,pages=data.pages,total=data.total,activities=data.homework_activities;
              const nonnegative=n=>Number.isSafeInteger(n)&&n>=0;
              if(!nonnegative(page)||page!==expectedPage||!nonnegative(pages)||!nonnegative(total)||activities.length>pageSize)return {state:'invalid'};
              const expectedPages=Math.ceil(total/pageSize);
              const expectedCount=Math.min(pageSize,Math.max(0,total-(page-1)*pageSize));
              let invalid=0,skipped=0,duplicates=0;
              let partial=(total===0?(pages!==0&&pages!==1):pages!==expectedPages||page>pages)||activities.length!==expectedCount;
              const candidates=[],titles=new Map();
              function deadline(value){
                if(value===null)return '';
                if(typeof value!=='string')return null;
                const match=value.match(/^(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})(?:\\.\\d{1,9})?(?:Z|[+-]\\d{2}:\\d{2})$/);
                if(!match)return null;
                const y=+match[1],m=+match[2],d=+match[3],h=+match[4],minute=+match[5],sec=+match[6];
                if(m<1||m>12||d<1||d>new Date(Date.UTC(y,m,0)).getUTCDate()||h>23||minute>59||sec>59)return null;
                const timestamp=Date.parse(value);return Number.isFinite(timestamp)?new Date(timestamp).toISOString():null;
              }
              for(const item of activities){
                if(!item||typeof item!=='object'||typeof item.published!=='boolean'||typeof item.type!=='string'||!item.type){invalid++;continue;}
                if(!item.published||item.type!=='homework'){skipped++;continue;}
                if(typeof item.title!=='string'||!item.title.trim()||item.title.trim().length>500){invalid++;continue;}
                const title=item.title.trim();titles.set(title,(titles.get(title)||0)+1);
                const due=deadline(item.deadline);
                if(!Number.isSafeInteger(item.id)||item.id<1||typeof item.submitted!=='boolean'||due===null){invalid++;continue;}
                // School rows historically derive their merge identity from the exact title.
                // Intentionally omit the provider's numeric homework id to preserve this.
                candidates.push({title,status:item.submitted?'已交':'未交',deadline:due});
              }
              const rows=candidates.filter(row=>titles.get(row.title)===1);
              for(const count of titles.values())if(count>1)duplicates+=count;
              const capped=pages>pageCap;partial=partial||invalid>0||duplicates>0||capped;
              const hasMore=page<pages;
              const explicitEmpty=page===1&&!partial&&!hasMore&&total===0&&activities.length===0;
              return {state:'page',page,pages,total,rawCount:activities.length,invalid,duplicates,skipped,partial,capped,hasMore,
                nextPage:hasMore&&page<pageCap?page+1:null,complete:!partial&&!hasMore&&page===1,
                explicitEmpty,rows};
            })()
            """.replace("EXPECTED_PAGE",String.valueOf(page)).replace("EXPECTED_SIZE",String.valueOf(PAGE_SIZE))
                .replace("EXPECTED_CAP",String.valueOf(MAX_PAGES)).replace("EXPECTED_COURSE",id);
    }
}
