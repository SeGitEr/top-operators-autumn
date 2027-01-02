const fs=require('fs'),vm=require('vm'),assert=require('assert');
const html=fs.readFileSync('app/src/main/assets/index.html','utf8');
const code=html.match(/<script>([\s\S]*?)<\/script>/)[1].replace(/\nrender\(\);\s*$/,'');
const el={style:{},classList:{toggle(){}},appendChild(){},hidden:false};
const context=vm.createContext({window:{},document:{getElementById(){return el},createElement(){return {...el}},body:el},localStorage:{getItem(){return null},setItem(){},removeItem(){}},console,assert,alert(){},confirm(){return true},setTimeout,clearTimeout});
vm.runInContext(code,context);
vm.runInContext(
"let o=blank('Окно');o.width='1400';o.height='1500';o.panels=[{mode:'left',role:'window',w:'1400',h:'1500',handleMm:'600',tops7:[{h:'400',mode:'fixed'}]}];"+
"assert(valid(o));let out=svg(o);assert(out.includes('data-row7=\"0\"'));assert(out.includes('data-handle=\"true\"'));assert(!profileSVG(o,true).includes('data-handle'));"+
"o.panels[0].handleMm='1200';assert(!valid(o));o.panels[0].handleMm='600';o.panels[0].tops7[0].h='1600';assert(!valid(o));"+
"let a=blank('Окно');a.width='1200';a.height='1400';a.panels=[panel()];a.shape7='arch';a.archRise7='400';assert(valid(a));assert(svg(a).includes(' A'));a.archRise7='1500';assert(!valid(a));"+
"a.shape7='trapezoid';a.shortHeight7='1000';assert(valid(a));a.shortHeight7='1400';assert(!valid(a));"+
"let b=blank('Балкон / лоджия');b.width='2000';b.height='1400';b.corner7='left';b.returnLeft7='700';b.returnLeftH7='1400';assert(valid(b));assert(svg(b).includes('Вид сверху'));assert(validItem6(b));b.returnLeft7='';assert(!valid(b));",context);
console.log('geometry tests passed');
