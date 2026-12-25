"use strict";
const $=id=>document.getElementById(id);let token="",timer=null,generation=0;
function clearStats(){for(const id of ["active","date"])$(id).textContent="—";$("versions").replaceChildren();$("trend").replaceChildren();}
function display(data){
  $("active").textContent=String(data.activeToday);$("date").textContent=data.day;
  const rows=$("versions");rows.replaceChildren();for(const item of data.versions){const tr=document.createElement("tr");for(const k of ["version","active"]){const td=document.createElement("td");td.textContent=String(item[k]);tr.append(td);}rows.append(tr);}
  const trend=$("trend");trend.replaceChildren();const max=Math.max(1,...data.history.map(x=>Number(x.active)));
  for(const item of [...data.history].reverse()){const row=document.createElement("div");row.className="bar";const label=document.createElement("span"),track=document.createElement("progress"),count=document.createElement("span");label.textContent=item.day;track.className="track";track.value=Number(item.active);track.max=max;count.textContent=String(item.active);row.append(label,track,count);trend.append(row);}
}
async function refresh(){
  if(!token)return;const g=generation;try{
    const r=await fetch("/api/admin/stats",{headers:{Authorization:"Bearer "+token},cache:"no-store"});
    if(g!==generation)return;
    if(!r.ok){if(r.status===401){disconnect();$("status").textContent="令牌无效";return;}throw new Error("连接失败");}
    const data=await r.json();if(g!==generation)return;display(data);$("status").textContent="已连接 · "+new Date(data.asOf).toLocaleTimeString("zh-CN",{timeZone:"Asia/Shanghai"});
  }catch{if(g===generation)$("status").textContent="暂未获取新数据，请稍后重试";}
}
function disconnect(){generation++;token="";$("secret").value="";if(timer)clearInterval(timer);timer=null;clearStats();$("status").textContent="未连接";}
$("connect").addEventListener("click",()=>{const s=$("secret").value.trim();if(s.length<32){$("status").textContent="请输入有效的管理令牌";return;}disconnect();token=s;refresh();timer=setInterval(refresh,30000);});
$("disconnect").addEventListener("click",disconnect);window.addEventListener("pagehide",disconnect);
