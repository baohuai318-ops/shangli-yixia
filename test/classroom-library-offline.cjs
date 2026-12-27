// Run from repo root with Node, Playwright and Chromium. All pages are local fixtures.
const {chromium}=require('playwright'), fs=require('node:fs'), assert=require('node:assert/strict');
const source=fs.readFileSync('src/org/unione/app/ClassroomLibraryActivity.java','utf8');
function script(name,vars={}){
  let js=source.split('static String '+name+'(')[1].split('"""')[1].replaceAll('\\\\','\\');
  for(const [key,value] of Object.entries(vars))js=js.replace(key,JSON.stringify(value));
  return js;
}
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM});
 try{
  const page=await browser.newPage();
  await page.route('**/*',route=>route.request().url()==='https://offline.invalid/'?
    route.fulfill({contentType:'text/html',body:'<body></body>'}):route.abort());
  await page.goto('https://offline.invalid/');
  const select=(name,options)=>'<select name="'+name+'">'+options.map(([v,t])=>'<option value="'+v+'">'+t+'</option>').join('')+'</select>';
  await page.setContent(select('CampusName',[['a','A'],['b','B']])+select('buildName',[['','全部'],['x','X']])+['floorNum','teachType','zyjc'].map(n=>select(n,[['','全部']])).join('')+
    '<input id="test1" value="2000-01-01"><button>查询</button>');
  const filters=()=>page.evaluate(script('filterScript'));
  await page.evaluate(()=>{window.jQuery={active:1};setTimeout(()=>{document.querySelector('[name=buildName]').add(new Option('X','y'));jQuery.active=0},1050)});
  await page.waitForTimeout(350);const first=await filters();
  await page.waitForTimeout(350);const second=await filters();
  assert.equal(second.state,'wait','at 700ms the delayed response is still pending, first state '+first.state);
  await page.waitForTimeout(500);
  const loaded=await filters();
  assert.equal(loaded.state,'ready');
  assert.deepEqual(loaded.fields.buildName.options.map(x=>x.value),['','x','y']);
  await page.evaluate(()=>{delete window.jQuery;window.angular={element:()=>({injector:()=>({get:()=>({pendingRequests:[{}]})})})}});
  assert.equal((await filters()).state,'wait');
  await page.evaluate(()=>{delete window.angular;document.querySelector('[name=CampusName]').onchange=()=>{const e=document.querySelector('[name=buildName]');setTimeout(()=>e.replaceChildren(...[...e.options].map(x=>x.cloneNode(true))),300)}});
  assert.equal(await page.evaluate(script('changeScript',{NAME:'CampusName',VALUE:'b'})),true);
  assert.equal((await filters()).state,'wait','old campus list must not be reused');
  await page.waitForTimeout(400);
  const rebuilt=await filters();
  assert.equal(rebuilt.state,'ready');assert.equal(rebuilt.fields.CampusName.selected,'b');
  assert.deepEqual(rebuilt.fields.buildName.options,loaded.fields.buildName.options);
  await page.evaluate(()=>{const e=document.querySelector('[name=buildName]');for(let i=0;i<15;i++)e.add(new Option('Z'+i,'z'+i));});
  assert.equal((await filters()).fields.buildName.options.length,18);
  assert.equal(await page.evaluate(script('changeScript',{NAME:'buildName',VALUE:'y'})),true);
  assert.equal((await filters()).fields.buildName.selected,'y');
  await page.evaluate(()=>document.querySelector('[name=buildName]').value='');
  const config={CampusName:'b',buildName:'',floorNum:'',teachType:'',zyjc:'',date:'2000-01-01'};
  await page.evaluate(()=>{
    document.body.insertAdjacentHTML('beforeend','<div class="dataTables_wrapper"><table id="tablelist1-table"><thead><tr>'+['','序号','校区','教室名称','教室类别','座位数','考试座位数','使用状态'].map(t=>'<th>'+t+'</th>').join('')+'</tr></thead><tbody><tr>'+['','1','B','X1','T','1','1','空闲'].map(t=>'<td>'+t+'</td>').join('')+'</tr></tbody></table><button disabled>上一页</button><button id="next">下一页</button></div>');
    document.querySelector('#next').onclick=()=>window.clicked=true;
    window.jQuery=()=>({off(){},on(){},DataTable:()=>({page:{info:()=>window.info}})});
    jQuery.fn={dataTable:{isDataTable:()=>true}};
    window.info={page:0,pages:2,start:0,end:1,recordsDisplay:2};
  });
  const table=()=>page.evaluate(script('tableScript'));
  const query=()=>page.evaluate(script('queryScript',{EXPECTED:config,ACTION:'query'}));
  const queryButton=page.locator('body > button');
  await queryButton.evaluate(e=>{e.disabled=true;e.textContent='查　询'});
  const disabled=await filters();
  assert.equal(disabled.state,'ready','a disabled query button must not block selecting filters');
  assert.equal(disabled.canQuery,false);
  assert.equal(await query(),false);
  await queryButton.evaluate(e=>{e.disabled=false;e.textContent='查询空教室'});
  assert.equal((await filters()).canQuery,true);
  assert.equal(await query(),true);
  await queryButton.evaluate(e=>{e.textContent='查询';e.insertAdjacentHTML('afterend','<a id="duplicate">查询</a>')});
  assert.equal(await query(),false);
  await page.evaluate(()=>document.querySelector('#duplicate').remove());
  await page.evaluate(()=>{
    const events={};window.emit=(key,...args)=>events[key+'.uniRoomQuery']?.({},...args);
    jQuery=()=>({off(){},on(k,f){events[k]=f},DataTable:()=>({page:{info:()=>window.info}})});
    jQuery.fn={dataTable:{isDataTable:()=>true}};
    window.settings={nTable:document.querySelector('table')};
    window.xhr={status:200};
    window.redraw=()=>{
      const body=settings.nTable.tBodies[0];
      body.innerHTML=body.innerHTML;
      emit('draw.dt',settings);
    };
  });
  assert.equal(await query(),true);
  assert.equal((await table()).networkProof,false);
  await page.evaluate(()=>{
    emit('ajaxSend',xhr,{url:'/unrelated'});
    emit('ajaxComplete',xhr);
    document.querySelector('thead th').textContent='*';
  });
  assert.equal((await table()).networkProof,false,'unrelated network and header change');
  await page.evaluate(()=>{emit('ajaxError',xhr)});
  assert.equal((await table()).state,'table','unrelated errors must not cancel a query');
  await queryButton.evaluate(e=>e.onclick=()=>{emit('preXhr.dt',settings,{draw:7});emit('ajaxSend',xhr,{url:'/read'})});
  for(let i=0;i<2;i++){
    assert.equal(await query(),true);
    await page.evaluate(()=>{emit('xhr.dt',settings,{draw:7,recordsFiltered:2},xhr);emit('ajaxComplete',xhr)});
    assert.equal((await table()).networkProof,false,'response without redraw');
    await page.evaluate(()=>redraw());
    assert.equal((await table()).networkProof,true,'same records redrawn after matching response');
  }
  await query();
  await page.evaluate(()=>{emit('xhr.dt',settings,{draw:6},xhr);redraw();emit('ajaxComplete',xhr)});
  assert.equal((await table()).networkProof,false,'late draw is not proof');
  await query();
  await page.evaluate(()=>{emit('xhr.dt',settings,{draw:7,error:'failed'},xhr);redraw();emit('ajaxComplete',xhr)});
  assert.equal((await table()).state,'failed');
  await query();
  await page.evaluate(()=>{xhr.status=429;emit('ajaxError',xhr);xhr.status=200});
  assert.equal((await table()).state,'failed');
  await queryButton.evaluate(e=>e.onclick=null);
  await query();
  await page.evaluate(()=>{window.original=settings.nTable.tBodies[0].innerHTML;window.emptyRow=t=>{settings.nTable.tBodies[0].innerHTML='<tr><td class="dataTables_empty">'+t+'</td></tr>';info={page:0,pages:0,start:0,end:0,recordsDisplay:0}}});
  for(const message of ['正在加载…','登录已失效','网络错误','未知提示']){
    await page.evaluate(m=>emptyRow(m),message);
    assert.notEqual((await table()).state,'table',message);
  }
  for(const message of ['暂无数据','没有找到匹配的记录','No data available in table']){
    await page.evaluate(m=>emptyRow(m),message);
    assert.equal((await table()).state,'table',message);
    assert.equal((await table()).networkProof,false);
  }
  await page.evaluate(()=>{settings.nTable.tBodies[0].innerHTML=original;info={page:0,pages:2,start:0,end:1,recordsDisplay:2}});
  const result=await table();
  assert.equal(result.next,true);assert.equal(result.prev,false);assert.equal(result.total,2);assert.equal(result.pages,2);
  assert.equal(await page.evaluate(script('queryScript',{EXPECTED:config,ACTION:'next'})),true);
  assert.equal(await page.evaluate(()=>window.clicked),true);
  await page.evaluate(()=>{info.end=2});
  assert.equal((await table()).state,'wait','incomplete DOM page');
  await page.evaluate(()=>{info.page=1;info.start=1;document.querySelector('#next').disabled=true;document.querySelector('.dataTables_wrapper button').disabled=false});
  assert.equal((await table()).prev,true);assert.equal((await table()).next,false);
  await page.evaluate(()=>{const prev=document.querySelector('.dataTables_wrapper button');prev.id='tablelist1-table_previous';prev.textContent='‹';prev.onclick=()=>window.wentBack=true});
  assert.equal((await table()).prev,true);
  assert.equal(await page.evaluate(script('queryScript',{EXPECTED:config,ACTION:'prev'})),true);
  assert.equal(await page.evaluate(()=>window.wentBack),true);
  await page.evaluate(()=>{window.__uniOneRoomQuery.failed=true});
  assert.equal((await table()).state,'failed');
  await page.evaluate(()=>{delete window.jQuery;delete window.__uniOneRoomQuery});
  assert.equal((await table()).total,null);
  await page.evaluate(()=>{
    const b=document.querySelector('[name=buildName]');
    document.querySelector('[name=CampusName]').onchange=()=>b.replaceChildren(new Option('全部',''),new Option('Z','z'));
  });
  assert.equal(await page.evaluate(script('changeScript',{NAME:'CampusName',VALUE:'a'})),true);
  const switched=await filters();
  assert.deepEqual(switched.fields.buildName.options.map(o=>o.value),['','z']);
  assert.equal(await page.evaluate(script('changeScript',{NAME:'buildName',VALUE:'x'})),false);
  await page.evaluate(()=>{const b=document.querySelector('[name=buildName]');b.replaceChildren()});
  assert.equal((await filters()).state,'wait');
  await page.evaluate(()=>{
    const b=document.querySelector('[name=buildName]');
    b.add(new Option('Z','z'));b.add(new Option('Other','z'));
  });
  assert.equal((await filters()).state,'wait');
  await page.evaluate(()=>{
    const b=document.querySelector('[name=buildName]');b.remove(1);
    const disabled=new Option('disabled','d');disabled.disabled=true;b.add(disabled);
    const hidden=new Option('hidden','h');hidden.hidden=true;b.add(hidden);
    const clone=b.cloneNode(true);clone.style.display='none';b.before(clone);
  });
  assert.deepEqual((await filters()).fields.buildName.options.map(o=>o.value),['z']);
  assert.equal(await page.evaluate(script('changeScript',{NAME:'buildName',VALUE:'d'})),false);
  assert.equal(await page.evaluate(script('changeScript',{NAME:'buildName',VALUE:'h'})),false);
  console.log('PASS delayed network, Angular pending, same-name options, same-list campus rebuild, late additions, paging, totals, incomplete rows and unknown total');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
