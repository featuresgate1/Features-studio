/* Original sculpted fantasy pieces and offline 3D arena. Three.js MIT. */
(function(){
'use strict';
const T=window.THREE;
let renderer,scene,camera,arena,figures,marks,tiles=[],modelCache={},cb,current,currentTargets=new Map(),orientation='w',angle=.14,host,lastDraw,drag=null,ready=false,frame=0;
const m=(c,rough=.65,metal=.25)=>new T.MeshStandardMaterial({color:c,roughness:rough,metalness:metal});
const mats={stoneA:m(0xb1a38b,.94,.03),stoneB:m(0x45524d,.95,.02),edge:m(0x514337,.86,.25),side:m(0x202521,.94,.03),gold:m(0x9b7341,.5,.65),dark:m(0x121719,.96,.02),w:m(0xd8bf91,.4,.34),b:m(0x495765,.36,.52),wa:m(0xc3914e,.4,.62),ba:m(0xb2bac0,.42,.63),wlight:m(0xe5d6b8,.54,.2),blight:m(0xa4b2bd,.48,.33),eye:m(0x1a1d20,.8,0),grass:m(0x15221e,.95,.05)};
function stoneTex(seed){
 const c=document.createElement('canvas');c.width=c.height=128;const ctx=c.getContext('2d');let state=seed;const rnd=()=>((state=(state*1664525+1013904223)>>>0)/4294967296);
 const img=ctx.createImageData(128,128);for(let y=0;y<128;y++)for(let x=0;x<128;x++){const i=(y*128+x)*4;let n=201+13*Math.sin(x*.17+Math.sin(y*.08)*4)+10*Math.cos(y*.19+x*.07)+(rnd()-.5)*31;let edge=Math.min(x,y,127-x,127-y);n-=Math.max(0,5-edge)*3;img.data[i]=img.data[i+1]=img.data[i+2]=n;img.data[i+3]=255}ctx.putImageData(img,0,0);
 ctx.globalAlpha=.18;ctx.strokeStyle='#242420';ctx.lineWidth=1;for(let n=0;n<9;n++){let x=rnd()*128,y=rnd()*128;ctx.beginPath();ctx.moveTo(x,y);for(let j=0;j<4;j++){x+=(rnd()-.5)*20;y+=(rnd()-.5)*18;ctx.lineTo(x,y)}ctx.stroke()}
 const tex=new T.CanvasTexture(c);tex.colorSpace=T.SRGBColorSpace;return tex;
}
mats.stoneA.map=stoneTex(21);mats.stoneB.map=stoneTex(62);mats.edge.map=stoneTex(101);
function mesh(geo,mat,x=0,y=0,z=0){let a=new T.Mesh(geo,mat);a.position.set(x,y,z);a.castShadow=true;a.receiveShadow=true;return a}
const box=(w,h,d,mat,x,y,z)=>mesh(new T.BoxGeometry(w,h,d),mat,x,y,z);
const cyl=(r1,r2,h,mat,x,y,z,n=16)=>mesh(new T.CylinderGeometry(r1,r2,h,n),mat,x,y,z);
const sph=(r,mat,x,y,z,sx=1,sy=1,sz=1)=>{let o=mesh(new T.SphereGeometry(r,12,8),mat,x,y,z);o.scale.set(sx,sy,sz);return o};
function tube(points,r,mat){const curve=new T.CatmullRomCurve3(points.map(v=>new T.Vector3(...v)));return mesh(new T.TubeGeometry(curve,8,r,6,false),mat)}
function profile(points,depth,mat){let s=new T.Shape();points.forEach(([x,y],i)=>i?s.lineTo(x,y):s.moveTo(x,y));s.closePath();let g=new T.ExtrudeGeometry(s,{depth,bevelEnabled:true,bevelSegments:1,steps:1,bevelSize:.025,bevelThickness:.025,curveSegments:4});g.translate(0,0,-depth/2);return mesh(g,mat)}
function piece(t,side){
 let k=t+side;if(modelCache[k])return modelCache[k].clone(true);
 let g=new T.Group(),body=mats[side],trim=mats[side+'a'],light=mats[side+'light'];
 g.add(cyl(.36,.4,.12,mats.side,0,.063,0,12),cyl(.36,.36,.045,trim,0,.142,0,16),cyl(.32,.36,.08,body,0,.19,0,16));
 let a=new T.Group();a.position.y=.23;g.add(a);
 if(t==='R'){
  a.add(cyl(.26,.3,.12,trim,0,.05,0,8),cyl(.22,.24,.48,body,0,.31,0,8),cyl(.29,.24,.11,trim,0,.57,0,8),cyl(.3,.29,.08,body,0,.65,0,8)); 
  for(let j=0;j<6;j++){let ang=j*Math.PI/3;const o=box(.14,.13,.14,body,Math.cos(ang)*.23,.74,Math.sin(ang)*.23);o.rotation.y=-ang;a.add(o);}
  for(let j=0;j<4;j++){let ang=j*Math.PI/2;let w=box(.08,.16,.024,mats.dark,Math.sin(ang)*.229,.32,Math.cos(ang)*.229);w.rotation.y=ang;a.add(w);}
 }else if(t==='C'){
  a.add(cyl(.22,.29,.15,trim,0,.09,0),mesh(new T.CylinderGeometry(.16,.27,.32,8),body,0,.28,0),sph(.19,body,0,.49,0,1.2,.68,.84),sph(.135,light,0,.64,0,1,.98,.9),cyl(.16,.15,.08,trim,0,.76,0,12));
  for(let j=0;j<6;j++){let ang=j*2*Math.PI/6;a.add(cyl(0,.058,.15,trim,Math.sin(ang)*.14,.85,Math.cos(ang)*.14,4));}
  a.add(sph(.06,trim,0,.93,0));
 }else if(t==='H'){
  let h=profile([[-.24,0],[-.18,.21],[-.15,.39],[-.06,.56],[-.12,.75],[-.01,.82],[.055,.69],[.14,.73],[.16,.61],[.3,.46],[.28,.32],[.15,.31],[.045,.42],[.02,.19],[.22,0]],.22,body);
  h.rotation.y=-.35;a.add(h);
  let mane=profile([[-.18,.21],[-.19,.47],[-.09,.67],[-.06,.77],[0,.64],[-.08,.54],[-.10,.37],[-.07,.2]],.27,trim);mane.rotation.y=-.35;a.add(mane);
  const e=sph(.027,mats.eye,.12,.57,.12);a.add(e);a.rotation.y=.12;
 }else if(t==='B'){
  let el=new T.Group();el.rotation.y=.56;a.add(el);
  el.add(sph(.25,body,0,.29,-.075,.96,1.0,1.35),sph(.19,body,0,.51,.15,.96,1,.9));
  for(let x of [-.20,.20]){el.add(sph(.18,trim,x,.52,.15,.58,1,.78));}
  for(let x of [-.14,.14])for(let z of [-.19,.08])el.add(cyl(.08,.095,.24,body,x,.12,z,8));
  el.add(tube([[0,.47,.30],[0,.30,.36],[0,.15,.4],[0,.12,.48],[0,.23,.50]],.066,body));
  for(let x of [-.12,.12]){let tusk=tube([[x,.39,.28],[x,.27,.38],[x,.28,.45]],.031,light);el.add(tusk);el.add(sph(.023,mats.eye,x,.55,.29));}
  el.add(sph(.08,trim,0,.67,.13,1,.52,.9));
 }else if(t==='V'){
  let l=new T.Group();l.rotation.y=-.5;a.add(l);
  l.add(sph(.21,body,0,.28,-.04,1,.85,1.5),sph(.205,trim,0,.50,.18,1.06,1.12,.86),sph(.141,light,0,.52,.28,1,.94,.75),sph(.095,body,0,.46,.37,1,.65,.75));
  for(let x of [-.1,.1]){l.add(sph(.052,body,x,.68,.21),sph(.023,mats.eye,x*.65,.55,.38));}
  for(let x of [-.13,.13])for(let z of [-.2,.15])l.add(cyl(.068,.09,.21,body,x,.115,z,8));
  l.add(tube([[0,.31,-.32],[.13,.36,-.42],[.23,.48,-.39]],.035,trim),sph(.065,trim,.23,.48,-.39));
 }else{
  a.add(cyl(.12,.20,.30,body,0,.18,0,8),sph(.145,body,0,.37,0,1.2,.73,.82),sph(.10,light,0,.49,0,1,1,.86),cyl(.10,.13,.12,trim,0,.58,0,8));
  let sh=profile([[-.125,.20],[.125,.20],[.125,.38],[0,.44],[-.125,.38]],.055,trim);sh.position.z=.14;a.add(sh);
  a.add(cyl(.024,.024,.62,trim,.23,.34,0,6),cyl(0,.06,.18,light,.23,.72,0,4));
 }
 modelCache[k]=g;return g.clone(true);
}
function addDecor(){
 const floor=mesh(new T.PlaneGeometry(100,100),mats.grass,0,-.54,0);floor.rotation.x=-Math.PI/2;floor.receiveShadow=true;scene.add(floor);
 const ring=mesh(new T.RingGeometry(6.5,6.57,64),mats.gold,0,-.53,0);ring.rotation.x=-Math.PI/2;scene.add(ring);
 // Four original sculpted corner monuments outside the battle grid.
 for(let x of [-5.12,5.12]) for(let z of [-5.12,5.12]){arena.add(box(.55,.2,.55,mats.side,x,-.15,z),cyl(.20,.27,.42,mats.edge,x,.15,z,6),cyl(.10,.20,.14,mats.gold,x,.43,z,6));let gem=mesh(new T.OctahedronGeometry(.15),new T.MeshStandardMaterial({color:0xc89d5c,emissive:0x966836,emissiveIntensity:.55,metalness:.5,roughness:.3}),x,.62,z);arena.add(gem);}
 const rim=box(9.42,.37,9.42,mats.edge,0,-.25,0);arena.add(rim,box(9.18,.12,9.18,mats.gold,0,-.08,0));
 const plinth=box(9.64,.2,9.64,mats.side,0,-.44,0);arena.add(plinth);
}
function init(el,tap){
 if(!T)return false;if(ready){cb=tap;return true}host=el;cb=tap;
 try{renderer=new T.WebGLRenderer({alpha:false,antialias:true,powerPreference:'low-power'});}catch(e){return false}
 renderer.setPixelRatio(Math.min(devicePixelRatio||1,1.6));renderer.outputColorSpace=T.SRGBColorSpace;renderer.toneMapping=T.ACESFilmicToneMapping;renderer.toneMappingExposure=1.12;renderer.shadowMap.enabled=true;renderer.shadowMap.type=T.PCFSoftShadowMap;renderer.setClearColor(0x111a18);host.appendChild(renderer.domElement);
 renderer.domElement.setAttribute('aria-label','لوحة ثلاثية الأبعاد؛ المس قطعة أو خانة');scene=new T.Scene();scene.background=new T.Color(0x111a18);scene.fog=new T.Fog(0x111a18,19,42);
 camera=new T.OrthographicCamera(-5.5,5.5,5.5,-5.5,0.1,70);arena=new T.Group();scene.add(arena);figures=new T.Group();marks=new T.Group();arena.add(figures,marks);
 const ambient=new T.HemisphereLight(0xe7e3ca,0x223b42,1.35);scene.add(ambient);
 const key=new T.DirectionalLight(0xffd6a1,2.45);key.position.set(-5,11,5);key.castShadow=true;key.shadow.mapSize.set(1024,1024);key.shadow.camera.left=-8;key.shadow.camera.right=8;key.shadow.camera.top=8;key.shadow.camera.bottom=-8;key.shadow.bias=-.0009;key.shadow.normalBias=.02;scene.add(key);
 const fill=new T.DirectionalLight(0x9dcce6,1.5);fill.position.set(6,7,-6);scene.add(fill);
 addDecor();
 for(let r=0;r<9;r++)for(let c=0;c<9;c++){let i=r*9+c,top=(r+c)%2?mats.stoneB:mats.stoneA,o=box(.98,.14,.98,[mats.side,mats.side,top,mats.side,mats.side,mats.side],c-4,0,r-4);o.userData.cell=i;tiles.push(o);arena.add(o);}
 ready=true;resize();
 window.addEventListener('resize',resize);
 renderer.domElement.addEventListener('pointerdown',e=>{drag={x:e.clientX,y:e.clientY,moved:false};renderer.domElement.setPointerCapture(e.pointerId)});
 renderer.domElement.addEventListener('pointermove',e=>{if(!drag)return;let dx=e.clientX-drag.x,dy=e.clientY-drag.y;if(Math.abs(dx)>9||Math.abs(dy)>10)drag.moved=true;});
 renderer.domElement.addEventListener('pointerup',e=>{if(drag&&!drag.moved)pick(e);drag=null;});renderer.domElement.addEventListener('pointercancel',()=>drag=null);
 renderer.domElement.addEventListener('webglcontextlost',e=>{e.preventDefault();host.dispatchEvent(new CustomEvent('arena-lost'))});
 return true;
}
function resize(){if(!ready||!host.clientWidth||!host.clientHeight)return;let w=host.clientWidth,h=host.clientHeight;renderer.setSize(w,h,false);let ar=w/h,span=5.65+Math.abs(angle)*.45;camera.left=-span;camera.right=span;camera.top=span/ar;camera.bottom=-span/ar;camera.updateProjectionMatrix();positionCamera();}
function positionCamera(){if(!ready)return;let base=orientation==='w'?0:Math.PI,dir=base+angle;camera.position.set(Math.sin(dir)*13.4,11.8,Math.cos(dir)*13.4);camera.lookAt(0,.0,0);paint();}
function paint(){if(!ready||!host.clientWidth||!host.clientHeight)return;cancelAnimationFrame(frame);frame=requestAnimationFrame(()=>renderer.render(scene,camera));}
function cleanup(g){while(g.children.length){const o=g.children[0];if(g===marks||o.userData.transient){o.geometry?.dispose();if(g===marks)o.material?.dispose();}g.remove(o);}}
function marker(i,action,sel){let c=i%9-4,r=Math.floor(i/9)-4,color=sel?0xf5c65d:action==='capture'?0xdf6a58:action==='stack'?0x8aead5:action==='last'?0xcfaa63:0xb2f0c6;
 let material=new T.MeshBasicMaterial({color,transparent:true,opacity:sel ? .93 : .8,depthWrite:false,depthTest:action==='last',side:T.DoubleSide});
 let geo=(sel||action==='stack'||action==='capture'||action==='last')?new T.RingGeometry(.36,.44,32):new T.CircleGeometry(.15,18);
 let a=mesh(geo,material,c,.071,r);a.rotation.x=-Math.PI/2;a.castShadow=false;a.receiveShadow=false;a.renderOrder=10;a.userData.cell=i;marks.add(a);
 if(action==='stack'||action==='capture'){let ring=mesh(new T.RingGeometry(.40,.46,32),material,c,.084,r);ring.rotation.x=-Math.PI/2;ring.castShadow=false;ring.renderOrder=10;marks.add(ring);}
}
const tierMats={};
function tierLabel(level,x,y,z,i){
 if(!tierMats[level]){let canvas=document.createElement('canvas');canvas.width=canvas.height=64;let c=canvas.getContext('2d');c.fillStyle='#1a2f29';c.beginPath();c.arc(32,32,29,0,Math.PI*2);c.fill();c.lineWidth=4;c.strokeStyle='#eac47c';c.stroke();c.fillStyle='#f5d69d';c.font='bold 37px system-ui';c.textAlign='center';c.textBaseline='middle';c.fillText(String(level),32,33);let texture=new T.CanvasTexture(canvas);texture.colorSpace=T.SRGBColorSpace;tierMats[level]=new T.SpriteMaterial({map:texture,depthTest:false,depthWrite:false,transparent:true});}
 let badge=new T.Sprite(tierMats[level]);badge.position.set(x+.24,y,z);badge.scale.set(.35,.35,.35);badge.renderOrder=12;badge.userData.cell=i;return badge;
}
function update(state,targets,selected,orient){
 if(!ready)return;current=state;currentTargets=targets;orientation=orient;cleanup(figures);cleanup(marks);
 if(state.last){if(state.last.from>=0)marker(state.last.from,'last',false);marker(state.last.to,'last',false);}
 targets.forEach((action,i)=>marker(i,action,false));if(selected!==null)marker(selected,'move',true);
 state.b.forEach((pile,i)=>{if(!pile.length)return;const top=pile[pile.length-1],x=i%9-4,z=Math.floor(i/9)-4;
 // Stacked units appear as layered metal bases beneath the active sculpture.
 for(let n=0;n<pile.length-1;n++){let p=pile[n];let stackbase=cyl(.365,.40,.14,mats[p.s],x,.13+n*.15,z,12);stackbase.userData.cell=i;stackbase.userData.transient=true;figures.add(stackbase);let rim=cyl(.38,.38,.036,mats[p.s+'a'],x,.21+n*.15,z,12);rim.userData.transient=true;figures.add(rim);}
 const model=piece(top.t,top.s);model.scale.set(1.02,1.16,1.02);model.position.set(x,.08+(pile.length-1)*.15,z);model.rotation.y=top.s==='w'?0:Math.PI;model.traverse(o=>{o.userData.cell=i;});figures.add(model);if(pile.length>1)figures.add(tierLabel(pile.length,x,1.12+(pile.length-1)*.15,z,i));
 });
 resize();positionCamera();
}
function pick(e){if(!current)return;const rect=renderer.domElement.getBoundingClientRect(),p=new T.Vector2((e.clientX-rect.left)/rect.width*2-1,-(e.clientY-rect.top)/rect.height*2+1),ray=new T.Raycaster();ray.setFromCamera(p,camera);
 const tileHit=ray.intersectObjects(tiles,false)[0];if(tileHit&&currentTargets.has(tileHit.object.userData.cell)){cb(tileHit.object.userData.cell);return;}const intersections=ray.intersectObjects([...tiles,figures],true);let hit=intersections.find(h=>h.object.userData.cell!==undefined);if(hit)cb(hit.object.userData.cell);}
function rotate(){angle=angle===.14?.34:angle===.34?-.24:.14;resize();positionCamera();}
function screenPoint(i){const p=new T.Vector3(i%9-4,.15,Math.floor(i/9)-4).project(camera),rect=renderer.domElement.getBoundingClientRect();return {x:rect.left+(p.x+1)*rect.width/2,y:rect.top+(1-p.y)*rect.height/2};}
// Render a three-piece cinematic key art scene using the actual in-game models.
function showcase(canvas){
 const r=new T.WebGLRenderer({canvas,antialias:true,preserveDrawingBuffer:true});r.setSize(900,560,false);r.outputColorSpace=T.SRGBColorSpace;r.toneMapping=T.ACESFilmicToneMapping;r.toneMappingExposure=1.18;r.shadowMap.enabled=true;r.shadowMap.type=T.PCFSoftShadowMap;
 const world=new T.Scene();world.background=new T.Color(0x17231c);world.fog=new T.Fog(0x17231c,5,16);
 const cam=new T.PerspectiveCamera(38,900/560,.1,60);cam.position.set(2.1,2.15,6.0);cam.lookAt(0,.66,0);
 const hemi=new T.HemisphereLight(0xd9e8d6,0x2a3941,1.6);world.add(hemi);
 const light=new T.DirectionalLight(0xffce8b,4);light.position.set(-3,5,3);light.castShadow=true;light.shadow.mapSize.set(1024,1024);light.shadow.camera.left=-4;light.shadow.camera.right=4;light.shadow.camera.top=4;light.shadow.camera.bottom=-4;world.add(light);
 const blue=new T.PointLight(0x9fcbe3,16,8);blue.position.set(3,2,-3);world.add(blue);
 for(let y=-3;y<=3;y++)for(let x=-4;x<=4;x++){let mat=(x+y)%2?mats.stoneA:mats.stoneB;world.add(box(.99,.15,.99,[mats.side,mats.side,mat,mats.side,mats.side,mats.side],x,-.1,y))}
 const hero=[['H','w',-.65,.5,.02,1.45],['C','w',.35,.2,-.30,1.68],['R','b',-.1,0,1.02,1.25],['B','b',1.2,0,.35,1.15]];
 for(const [t,s,x,y,z,k] of hero){let q=piece(t,s);q.position.set(x,y,z);q.scale.setScalar(k);q.rotation.y=t==='H'?.25:-.35;world.add(q);if(y)world.add(cyl(.48,.53,y,mats.edge,x,y/2,z,12));}
 for(let x of [-2.5,2.5]){for(let z of [-2,-3]){world.add(box(.42,1.8,.42,mats.side,x,.9,z),box(.55,.11,.55,mats.gold,x,1.86,z));}}
 r.render(world,cam);return canvas.toDataURL('image/png');
}
window.Arena3D={init,update,rotate,resize,screenPoint,showcase};
})();
