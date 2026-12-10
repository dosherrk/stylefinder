const fs=require('fs');
global.window=global;
const src=fs.readFileSync('catalog_js.txt','utf8').replace('const CATALOG=','global.CATALOG=');
eval(src);
eval(fs.readFileSync('js_engine.js','utf8'));
const E=global.OutfitEngine;
console.log('каталог:',CATALOG.length);
const tests=[['streetwear','m','winter',60000],['oldmoney','f','all',150000],['goth','f','winter',40000],['balletcore','f','summer',50000],['coquette','m','all',80000],['cottagecore','f','demi',35000],['archive','u','all',200000],['preppy','m','all',null],['y2k','f','summer',30000],['sport','m','all',20000],['boho','f','summer',25000],['avantgarde','u','winter',400000]];
let fails=0;
for(const [s,g,se,b] of tests){
  const t0=Date.now();
  const r=E.build(s,g,se,b);
  const ms=Date.now()-t0;
  const ok= r.items.length>0 && r.withinBudget;
  if(!ok) fails++;
  console.log((ok?'✓':'✗'),s,g,se,'бюджет',b,'→',r.total+'₽',r.items.length+'шт',ms+'мс','adapted:'+r.adapted,'tooLow:'+r.tooLow);
  console.log('   ', r.items.map(i=>i.brand+' '+i.name.replace(/^[А-Яа-яЁё]+ /,'')).join(' / ').slice(0,140));
}
console.log('\nпровалов:', fails);
