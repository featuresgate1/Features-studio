const assert=require('node:assert/strict'),E=require('./app/src/main/assets/engine.js');
let s=E.fresh();
for(const side of ['w','b']) {
  assert.equal(s.b.flat().filter(p=>p.s===side).length+Object.values(s.res[side]).reduce((a,b)=>a+b,0),16);
  assert.equal(new Set(s.b.flat().filter(p=>p.s===side).map(p=>p.t)).size,6)
}
assert.equal(E.all(s).length>0,true);
let m=E.all(s).find(x=>x.action==='drop');assert(m);assert(E.act(s,m));assert.equal(s.res.w.S,1);assert.equal(s.turn,'b');
assert.equal(E.act(s,{from:0,to:80,action:'move'}),false);
s=E.fresh();s.b=Array.from({length:81},()=>[]);s.b[40]=[{s:'w',t:'R'}];s.b[42]=[{s:'w',t:'B'}];s.b[4]=[{s:'b',t:'C'}];s.b[76]=[{s:'w',t:'C'}];s.res={w:{},b:{}};
m=E.moves(s,40).find(x=>x.to===42);assert.equal(m.action,'stack');assert(E.act(s,m));assert.equal(s.b[42].length,2);
s.turn='w';s.b[60]=[{s:'b',t:'S'},{s:'b',t:'S'},{s:'b',t:'S'}];assert(!E.moves(s,42).some(m=>m.to===60));
s=E.fresh();let start=Date.now();for(let i=0;i<36&&!s.winner;i++){let m=E.ai(s,i%3===0?'hard':'medium');assert(m);assert(E.act(s,m));} console.log('OK · six types, reserves, invalid move, stacking, attack constraints, AI simulation',Date.now()-start+'ms',s.ply);
s=E.fresh();s.b=Array.from({length:81},()=>[]);s.res={w:{S:1},b:{}};s.b[40]=[{s:'w',t:'S'},{s:'w',t:'R'}];s.b[42]=[{s:'b',t:'S'},{s:'b',t:'B'},{s:'b',t:'H'}];s.b[76]=[{s:'w',t:'C'}];s.b[4]=[{s:'b',t:'C'}];assert(!E.moves(s,40).some(x=>x.to===42));s.b[42].pop();m=E.moves(s,40).find(x=>x.to===42);assert.equal(m.action,'capture');assert(E.act(s,m));assert.equal(s.capt.w.length,2);assert.equal(s.b[40].length,1);assert.equal(s.b[42].length,1);s.turn='w';assert(!E.drops(s,'S').some(m=>m.to===40));
s.b[42]=[{s:'w',t:'R'}];s.b[43]=[{s:'w',t:'C'}];assert(!E.moves(s,42).some(x=>x.to===43));assert(!E.moves(s,43).some(x=>x.to===42));
s.b[43]=[{s:'b',t:'C'}];m=E.moves(s,42).find(x=>x.to===43);assert(E.act(s,m));assert.equal(s.winner,'w');console.log('OK · tower height, complete capture, drop zone, commander restriction and win');
