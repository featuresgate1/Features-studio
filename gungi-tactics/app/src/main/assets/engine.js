/* Independent tactical board game, all rules and artwork original. */
(function(root){
'use strict';
const SIZE=9, TYPES=['C','V','R','B','H','S'];
const PIECES={
 C:{ar:'الملك',en:'King',value:1000,desc:'خطوة واحدة في أي اتجاه. لا يدخل في برج.'},
 V:{ar:'الأسد',en:'Lion',value:7,desc:'ينقض خطوة في أي اتجاه؛ في المستويين ٢ و٣ تمتد حركته المستقيمة إلى خطوتين.'},
 R:{ar:'القلعة',en:'Castle',value:5,desc:'يتحرك أفقياً ورأسياً حتى خانتين، وتضاف خانة واحدة لكل مستوى إضافي.'},
 B:{ar:'الفيل',en:'Elephant',value:4,desc:'يتحرك قطرياً حتى خانتين، وتضاف خانة واحدة لكل مستوى إضافي.'},
 H:{ar:'الحصان',en:'Horse',value:4,desc:'يقفز على شكل L فوق القطع؛ في المستوى الثالث يتحرك أيضاً خطوة مستقيمة.'},
 S:{ar:'الجندي',en:'Soldier',value:1,desc:'يتقدم خانة مستقيمة ويأسر قطرياً للأمام. في المستوى ٢ يتحرك جانبياً، وفي المستوى ٣ يستطيع التراجع خانة.'}
};
const other=s=>s==='w'?'b':'w', inBoard=(r,c)=>r>=0&&r<9&&c>=0&&c<9;
const clone=s=>JSON.parse(JSON.stringify(s));
function fresh(){const b=Array.from({length:81},()=>[]); const back=['R','H','B','V','C','B','H','R',null];
 for(const side of ['w','b']){
   const home=side==='w'?8:0, front=side==='w'?6:2;
   back.forEach((t,c)=>{if(t)b[home*9+(side==='w'?c:8-c)].push({s:side,t})});
   [0,1,3,5,7,8].forEach(c=>b[front*9+c].push({s:side,t:'S'}));
 }
 return {b,turn:'w',res:{w:{S:2},b:{S:2}},capt:{w:[],b:[]},log:[],winner:null,last:null,ply:0};
}
const top=c=>c[c.length-1];
function moves(s,i,side=s.turn){
 const pile=s.b[i],p=top(pile); if(!p||p.s!==side)return [];
 const r=Math.floor(i/9),c=i%9,lv=pile.length,f=side==='w'?-1:1,out=[];
 const seen=new Set();
 const add=(rr,cc,kind='all')=>{
  if(!inBoard(rr,cc))return false;const j=rr*9+cc,q=s.b[j],t=top(q);
  let action=null;
  if(!t&&kind!=='capture')action='move';
  if(t&&t.s===side&&q.length<3&&p.t!=='C'&&t.t!=='C'&&kind!=='capture')action='stack';
  if(t&&t.s!==side&&lv>=q.length&&kind!=='quiet')action='capture';
  if(action&&!seen.has(j)){out.push({from:i,to:j,action});seen.add(j);}
  return q.length===0;
 };
 const ortho=[[1,0],[-1,0],[0,1],[0,-1]],diag=[[1,1],[1,-1],[-1,1],[-1,-1]];
 function ray(dirs,n){for(const [dr,dc] of dirs)for(let k=1;k<=n;k++)if(!add(r+dr*k,c+dc*k))break;}
 if(p.t==='C')ray(ortho.concat(diag),1);
 if(p.t==='V'){ray(ortho,lv===1?1:2);ray(diag,1);}
 if(p.t==='R')ray(ortho,lv+1);
 if(p.t==='B')ray(diag,lv+1);
 if(p.t==='H'){for(const [dr,dc] of [[2,1],[2,-1],[-2,1],[-2,-1],[1,2],[-1,2],[1,-2],[-1,-2]])add(r+dr,c+dc);if(lv===3)ray(ortho,1);}
 if(p.t==='S'){add(r+f,c,'quiet');add(r+f,c-1,'capture');add(r+f,c+1,'capture');if(lv>=2){add(r,c-1);add(r,c+1);} if(lv===3)add(r-f,c,'quiet');}
 return out;
}
function drops(s,t,side=s.turn){if(!(s.res[side][t]>0))return [];let a=[];for(let i=0;i<81;i++){const r=Math.floor(i/9);if(!s.b[i].length&&(side==='w'?r>=6:r<=2))a.push({from:-1,to:i,action:'drop',t});}return a;}
function all(s,side=s.turn){if(s.winner)return [];let a=[];for(let i=0;i<81;i++)a.push(...moves(s,i,side));for(const t of TYPES)a.push(...drops(s,t,side));return a;}
function coord(i){return String.fromCharCode(65+i%9)+(9-Math.floor(i/9));}
function act(s,m,validate=true){if(s.winner)return false;let side=s.turn;if(validate&&!all(s).some(x=>x.from===m.from&&x.to===m.to&&x.action===m.action&&x.t===m.t))return false;let p;
 if(m.action==='drop'){p={s:side,t:m.t};s.res[side][m.t]--;s.b[m.to].push(p);}
 else {p=s.b[m.from].pop();if(m.action==='capture'){const captured=s.b[m.to];s.capt[side].push(...captured);if(captured.some(x=>x.t==='C'))s.winner=side;s.b[m.to]=[];}s.b[m.to].push(p);}
 s.ply++;s.last={...m};s.log.push({s:side,t:p.t,text:(m.from===-1?'احتياطي':coord(m.from))+' '+(m.action==='capture'?'×':m.action==='stack'?'↑':'→')+' '+coord(m.to),action:m.action});s.turn=other(side);if(!s.winner&&!all(s).length)s.winner=side;return true;
}
function evaluate(s,side){if(s.winner)return s.winner===side?1e5:-1e5;let v=0;for(let i=0;i<81;i++){const q=s.b[i];for(const p of q){let sign=p.s===side?1:-1,dist=Math.abs(i%9-4)+Math.abs(Math.floor(i/9)-4);v+=sign*(PIECES[p.t].value+(p.t==='C'?0:(8-dist)*.09));}if(q.length>1)v+=(top(q).s===side?1:-1)*(.6*(q.length-1));}
 for(const a of ['w','b'])for(const t of TYPES)v+=(a===side?1:-1)*(s.res[a][t]||0)*PIECES[t].value*.65;
 return v;}
function scoreMove(s,m,side){const t=clone(s);act(t,m,false);return evaluate(t,side)+(Math.random()*.12);}
function ai(s,level){let side=s.turn,opt=all(s);if(!opt.length)return null;let ranked=opt.map(m=>({m,v:scoreMove(s,m,side)})).sort((a,b)=>b.v-a.v);if(level==='medium')return ranked[Math.floor(Math.random()*Math.min(3,ranked.length))].m;
 let best=-Infinity,choice=ranked[0].m;for(const {m} of ranked.slice(0,16)){const t=clone(s);act(t,m,false);let worst=evaluate(t,side);if(!t.winner){worst=Infinity;for(const reply of all(t)){const u=clone(t);act(u,reply,false);worst=Math.min(worst,evaluate(u,side));}}if(worst>best){best=worst;choice=m;}}return choice;}
function pickAI(s,level){if(level!=='easy')return ai(s,level);let a=all(s);if(!a.length)return null;let win=a.find(m=>m.action==='capture'&&s.b[m.to].some(p=>p.t==='C'));if(win)return win;let caps=a.filter(m=>m.action==='capture');let opts=caps.length&&Math.random()<.68?caps:a;return opts[Math.floor(Math.random()*opts.length)];}
const api={SIZE,TYPES,PIECES,fresh,clone,top,other,moves,drops,all,act,coord,ai:pickAI,evaluate};
if(typeof module!=='undefined')module.exports=api;else root.Engine=api;
})(typeof self!=='undefined'?self:this);
