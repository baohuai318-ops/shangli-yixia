// Test the exact meterScript() from compiled Java: pass its UTF-8 output as argv[2].
const fs=require('fs'),vm=require('vm'),assert=require('assert/strict');
const script=fs.readFileSync(process.argv[2],'utf8').replace(/^\uFEFF/,'');
const example={Status:200,Success:true,Data:{HasZM:true,ZMFlg:true,HasKT:true,KTFlg:true,
    SurplusZM:'12.34 度',SurplusZMMoney:'-2.10 元',SurplusKT:'0 度',SurplusKTMoney:'3.01 元',
    StudentId:'SYNTHETIC_ID',StudentName:'SYNTHETIC_NAME',SSDZ:'SYNTHETIC_ROOM'}};
const run=(data,overrides={},raw=false)=>JSON.parse(JSON.stringify(vm.runInNewContext(script,{
  location:{origin:'https://ssgl.usst.edu.cn',pathname:'/api/Voucher/GetDormElectricityFees',search:'?IsLoadData=false',...overrides},
  document:{body:{innerText:raw?data:JSON.stringify(data)}}
})));
const patch=extra=>({...example,Data:{...example.Data,...extra}});
let result=run(example);
assert.equal(result.lightingKwh,'12.34');
assert.equal(result.lightingMoney,'-2.10');
assert.equal(result.airKwh,'0');
assert.equal(result.airMoney,'3.01');
assert.ok(result.hasLighting&&result.hasAir&&result.lightingAvailable&&result.airAvailable);
assert.ok(!JSON.stringify(result).includes('SYNTHETIC'));
assert.deepEqual(run(patch({HasKT:false,KTFlg:false,SurplusKT:null,SurplusKTMoney:null})),{
  hasLighting:true,hasAir:false,lightingAvailable:true,airAvailable:false,lightingMoney:'-2.10',lightingKwh:'12.34',airMoney:null,airKwh:null
});
assert.equal(run(patch({ZMFlg:false})).lightingMoney,null);
assert.equal(run(patch({SurplusZM:'10 元'})).lightingKwh,null);
assert.equal(run(patch({SurplusZMMoney:'NaN'})).lightingMoney,null);
assert.equal(run({...example,Status:999}).error,'auth');
assert.equal(run({...example,Success:false}).error,'invalid');
assert.equal(run({...example,Data:{}}).error,'invalid');
assert.equal(run(example,{origin:'https://evil.example'}).error,'auth');
assert.equal(run(example,{pathname:'/api/another'}).error,'auth');
assert.equal(run(example,{search:'?wrong=true'}).error,'auth');
assert.equal(run('not JSON',{},true).error,'invalid');
assert.equal(run('',{},true).error,'pending');
console.log('18 exact dorm meter projection fixtures passed');