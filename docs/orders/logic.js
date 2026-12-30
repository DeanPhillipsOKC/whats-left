// A small raid with the simple fight: one choice a turn, slow and stupid dead in numbers, and somebody who does a job for you.
// Distances are in steps. Positions sit on a lattice of a quarter of a step, so the same choices always give the same raid.
const Q=.25,TOUCH=1.2,GO=3,LOUD=24,HP=10,EN=3;
const KINDS={slow:{n:'Shambler',hp:2,go:1.25,bite:1},fast:{n:'Runner',hp:1,go:3,bite:1},big:{n:'Big one',hp:5,go:1,bite:2}};
const WHO={you:{name:'You',hit:2,noise:3,odds:85,arm:'bat'},mara:{name:'Mara',hit:1,noise:2,odds:80,arm:'hammer'}};
const ODDS={shove:90,special:90};
const JOBS={protect:'Protect me',search:'Search ahead',stay:'Stay here',out:'Get out'};
// # wall, D door inside, E the way in and out, W a window that the dead can come through. A letter from a to n is one of the dead.
const MAP=['#############','#*.L#...aK..#','#...#.......#','#.b.#....cK.W','#...D.......#','#S..#.......#','###D######D##','#..od.p.#f..#','#F.eT.q.#S.S#','#C.g....D.h.#','#C..i...#S.S#','W....T..#jt.#','####D####.uk#','#....m.D....#','#.S..S.#S.S.#','#.y....#..l.#','##E##########'];
const H=MAP.length,L=MAP[0].length,BOX={S:'Shelf',C:'Cupboard',F:'Fridge',K:'Desk',L:'Locker','*':'Medicine cabinet'};
const LOOT={'*':['medicine'],S:['beans','peaches','bandage','nails','rope','bandage','bullets','crackers','beans',null],C:['crackers','beans'],F:['water'],K:['pills','light'],L:['jacket']};
const NAMES=[[2,2,'Storeroom'],[8,2,'Office'],[5,9,'Kitchen'],[10,9,'Shop'],[3,13,'Front hall']];
const DEAD={a:['slow',1,0],b:['big',1,0],c:['slow',0,1],d:['slow',0,-1],e:['slow',-1,0],g:['slow',0,-1],i:['slow',1,0],f:['slow',0,-1],h:['slow',1,0],j:['slow',0,1],k:['slow',1,0],l:['fast',1,0],o:['slow',-1,0],p:['slow',1,0],q:['slow',0,-1],r:['slow',-1,0],s:['slow',1,0],t:['slow',1,0],u:['slow',-1,0]};
const cell=(x,y)=>(MAP[y]||'')[x]||'#',hardAt=(x,y)=>'#TSCFKL*'.includes(cell(x,y));
const ROOM=[];{let n=0;for(const[x,y]of NAMES){const st=[[x,y]];while(st.length){const[a,b]=st.pop(),k=b*L+a;if('#DEW'.includes(cell(a,b))||ROOM[k]!=null)continue;ROOM[k]=n;st.push([a+1,b],[a-1,b],[a,b+1],[a,b-1])}n++}}
const roomOf=p=>{const r=ROOM[Math.round(p.y)*L+Math.round(p.x)];return r==null?-1:r};
const roll=(s,p)=>{s.r=(s.r+0x6D2B79F5)|0;let t=Math.imul(s.r^s.r>>>15,1|s.r);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296*100<p};
const far=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y),up=p=>p.hp>0,team=s=>s.people.filter(p=>up(p)&&p.with),me=s=>s.people[0],pal=s=>s.people[1];
const WALL=new Map,wall=(x,y,r=.27)=>{const k=x*4000+y*4;let v=WALL.get(k);if(v===undefined){v=false;for(let i=Math.floor(x-r+.5);i<=Math.floor(x+r+.499)&&!v;i++)for(let j=Math.floor(y-r+.5);j<=Math.floor(y+r+.499);j++)if(hardAt(i,j)){v=true;break}WALL.set(k,v)}return v};
const shutAt=(s,x,y)=>{const i=Math.round(x),j=Math.round(y);return cell(i,j)==='D'&&!s.open.includes(j*L+i)};
const sees=(s,a,b)=>{const n=Math.ceil(far(a,b)*4);for(let i=1;i<n;i++){const x=a.x+(b.x-a.x)*i/n,y=a.y+(b.y-a.y)*i/n;if(cell(Math.round(x),Math.round(y))==='#'||shutAt(s,x,y))return false}return true};
const touch=(s,a,b)=>{if(far(a,b)>TOUCH)return false;for(const k of[.3,.5,.7]){const x=a.x+(b.x-a.x)*k,y=a.y+(b.y-a.y)*k;if(hardAt(Math.round(x),Math.round(y))||shutAt(s,x,y))return false}return true};
const near=(b,x,y,r=.55)=>(b.x-x)**2+(b.y-y)**2<r;
const face=(p,x,y)=>{const d=Math.hypot(x-p.x,y-p.y);if(d>.01){p.fx=(x-p.x)/d;p.fy=(y-p.y)/d}};
function start(seed=1){const s={r:seed|0,turn:0,noise:0,due:[],pack:[],bottles:3,over:null,ids:1,open:[],seen:[],boxes:[],people:[],dead:[],known:[],hurt:0,killed:0,quiet:0};
MAP.forEach((r,y)=>[...r].forEach((c,x)=>{const w={y:'you',m:'mara'}[c];if(w)s.people.push({id:w,x,y,hp:w==='you'?HP:6,max:w==='you'?HP:6,en:EN,maxEn:EN,with:w==='you',job:'protect',bag:[],fx:0,fy:w==='you'?-1:1,...WHO[w]});if(BOX[c])s.boxes.push({k:y*L+x,c,x,y});if(DEAD[c]){const d=DEAD[c];s.dead.push({id:s.ids++,k:d[0],hp:KINDS[d[0]].hp,x,y,fx:d[1],fy:d[2],down:0,after:null,to:null,fool:0,lost:0})}}));
s.people.sort(a=>a.id==='you'?-1:1);
const bag={};for(const b of s.boxes){if(!bag[b.c]){bag[b.c]=LOOT[b.c].slice();for(let i=bag[b.c].length-1;i>0;i--){roll(s,0);const j=(s.r>>>0)%(i+1);[bag[b.c][i],bag[b.c][j]]=[bag[b.c][j],bag[b.c][i]]}}b.has=bag[b.c].shift()??null;b.left=2;b.room=[[0,1],[0,-1],[1,0],[-1,0]].map(([a,c])=>ROOM[(b.y+c)*L+b.x+a]).find(r=>r!=null)}
look(s,[]);return s}
const key=(x,y)=>Math.round(x/Q)*1000+Math.round(y/Q);
function flood(from,max,ok){const h=[[0,Math.round(from.x/Q),Math.round(from.y/Q),null]],at=new Map,lim=max/Q*10+.1,push=e=>{let i=h.length;h.push(e);while(i){const p=i-1>>1;if(h[p][0]<=e[0])break;h[i]=h[p];i=p}h[i]=e},pop=()=>{const t=h[0],e=h.pop();if(h.length){let i=0;for(;;){let c=2*i+1;if(c>=h.length)break;if(c+1<h.length&&h[c+1][0]<h[c][0])c++;if(h[c][0]>=e[0])break;h[i]=h[c];i=c}h[i]=e}return t},room=new Map,can=(i,j)=>{const k=i*1000+j;let v=room.get(k);if(v===undefined)room.set(k,v=ok(i*Q,j*Q));return v};
while(h.length){const[d,i,j,p]=pop(),k=i*1000+j;if(at.has(k))continue;const c={x:i*Q,y:j*Q,d:d*Q/10,from:p};at.set(k,c);for(let a=-1;a<2;a++)for(let b=-1;b<2;b++){if(!a&&!b)continue;const e=d+(a&&b?14:10);if(e>lim||at.has((i+a)*1000+j+b)||!can(i+a,j+b))continue;push([e,i+a,j+b,c])}}return at}
const trail=c=>{const o=[];while(c&&c.from){o.unshift({x:c.x,y:c.y});c=c.from}return o};
const paths=(s,p)=>{const Z=s.dead.filter(z=>team(s).some(q=>far(q,z)<12&&sees(s,q,z)));return flood(p,60,(x,y)=>!wall(x,y)&&!Z.some(z=>near(z,x,y))&&(roomOf({x,y})<0||s.seen.includes(roomOf({x,y})))&&cell(Math.round(x),Math.round(y))!=='W')};
const stands=(s,p,c)=>!s.people.some(q=>q!==p&&up(q)&&near(q,c.x,c.y,.6));
const best=(s,p,at,good)=>{let b=null;for(const c of at.values())if((!b||c.d<b.d)&&good(c)&&stands(s,p,c))b=c;return b};
const biting=(s,z)=>{if(z.down||z.fool||!z.after)return null;const a=s.people.find(q=>q.id===z.after);if(a&&up(a)&&touch(s,z,a))return a;return team(s).find(q=>touch(s,z,q))||null},on=(s,p)=>s.dead.filter(z=>biting(s,z)===p);
const inView=s=>s.dead.filter(z=>team(s).some(p=>far(p,z)<10&&sees(s,p,z))),hunting=s=>inView(s).filter(z=>z.after),fights=s=>hunting(s).some(z=>far(z,me(s))<8);
const behind=(p,z)=>{const dx=z.x-p.x,dy=z.y-p.y;return(dx*z.fx+dy*z.fy)/((Math.hypot(dx,dy)||1)*(Math.hypot(z.fx,z.fy)||1))>.3};
const sure=(p,z)=>z.down>0||!z.after&&(z.k!=='big'),pace=(s,p)=>[GO,2,1.5][on(s,p).length]??0;
/** One noise for the whole building. The nearest hear it and come to look. */
const loud=(s,p,n,out)=>{if(!n)return;s.noise+=n;s.made=1;out.push({t:'noise',id:p.id,x:p.x,y:p.y,n,to:Math.min(LOUD,s.noise)});for(const z of s.dead)if(!z.after&&!z.down&&!z.fool&&(far(z,p)<n*2+1&&sees(s,z,p)||far(z,p)<n))z.to={x:p.x,y:p.y};if(s.noise>=LOUD){s.noise=10;s.due.push({t:s.turn+3,x:p.x,y:p.y,n:4});out.push({t:'heard'})}};
function look(s,out){for(const p of team(s)){const r=roomOf(p);if(r>=0&&!s.seen.includes(r)){s.seen.push(r);out.push({t:'room',r,id:p.id})}}}
function step(s,p,c,max,out){const way=trail(c),go=[{x:p.x,y:p.y}];let d=0;for(const q of way){const l=go[go.length-1];d+=Math.hypot(q.x-l.x,q.y-l.y);if(d>max+.01||s.dead.some(z=>near(z,q.x,q.y,.5)))break;if(shutAt(s,q.x,q.y)){const i=Math.round(q.x),j=Math.round(q.y);s.open.push(j*L+i);out.push({t:'open',x:i,y:j,id:p.id});for(const[a,b]of[[1,0],[-1,0],[0,1],[0,-1]]){const r=ROOM[(j+b)*L+i+a];if(r!=null&&!s.seen.includes(r)){s.seen.push(r);out.push({t:'room',r,id:p.id})}}go.push(q);break}go.push(q)}
while(go.length>1&&!stands(s,p,go[go.length-1]))go.pop();if(go.length<2)return{moved:false};const a=go[go.length-2],b=go[go.length-1];p.x=b.x;p.y=b.y;face(p,b.x*2-a.x,b.y*2-a.y);out.push({t:'walk',id:p.id,path:go});return{moved:true,there:b.x===c.x&&b.y===c.y}}
const drop=(s,z,n,out)=>{z.down=Math.max(z.down,n);out.push({t:'fall',id:z.id})};
function wound(s,z,d,out){z.hp-=d;out.push({t:'hit',id:z.id,x:z.x,y:z.y,d,dies:z.hp<=0});if(z.hp<=0){s.dead=s.dead.filter(q=>q!==z);s.killed++}}
const wake=(z,p)=>{if(!z.after){z.after=p.id;z.woke=1}z.to=null;z.lost=0};
function strike(s,p,z,out){const ok=sure(p,z);face(p,z.x,z.y);out.push({t:'strike',id:p.id,z:z.id,x:z.x,y:z.y});if(ok||roll(s,p.odds))wound(s,z,ok?Math.max(p.hit,z.k==='big'?3:9):p.hit,out);else out.push({t:'miss',x:z.x,y:z.y});if(s.dead.includes(z))wake(z,p);loud(s,p,ok?1:p.noise,out)}
/** Moves one of the dead away. Whoever it runs into falls too, and so do those behind them. */
function push(s,p,z,how,out){const d=far(p,z)||1,ux=(z.x-p.x)/d,uy=(z.y-p.y)/d;let to={x:z.x,y:z.y},hit=[];for(let k=.25;k<=how;k+=.25){const x=Math.round((z.x+ux*k)/Q)*Q,y=Math.round((z.y+uy*k)/Q)*Q;if(wall(x,y)||shutAt(s,x,y))break;const b=s.dead.filter(b=>b!==z&&near(b,x,y,.75));hit.push(...b.filter(q=>!hit.includes(q)));if(s.people.some(q=>q!==p&&up(q)&&near(q,x,y,.4)))break;if(b.length&&how<2)break;if(!s.dead.some(b=>b!==z&&near(b,x,y,.4)))to={x,y}}
if(to.x!==z.x||to.y!==z.y){out.push({t:'push',id:z.id,...to});z.x=to.x;z.y=to.y}drop(s,z,2,out);for(const b of hit){wake(b,p);drop(s,b,2,out)}return hit}
function shove(s,p,z,out){face(p,z.x,z.y);out.push({t:'shove',id:p.id,z:z.id,x:z.x,y:z.y});loud(s,p,1,out);wake(z,p);if(z.k==='big'||!roll(s,ODDS.shove)){out.push({t:'miss',x:z.x,y:z.y,big:z.k==='big'});return}push(s,p,z,1.25,out)}
function special(s,p,z,out){face(p,z.x,z.y);p.en--;out.push({t:'strike',id:p.id,z:z.id,x:z.x,y:z.y,big:1});loud(s,p,5,out);if(!roll(s,ODDS.special)){out.push({t:'miss',x:z.x,y:z.y});wake(z,p);return}wake(z,p);const crowd=s.dead.filter(q=>q!==z&&far(q,z)<1.45&&sees(s,z,q)),hit=push(s,p,z,3,out);for(const q of crowd)if(!hit.includes(q)){wake(q,p);drop(s,q,2,out);hit.push(q)}wound(s,z,3,out);for(const q of hit)wound(s,q,1,out)}
const say=(p,t,out)=>out.push({t:'say',id:p.id,w:t});
const walkTo=(s,p,good,max,out)=>{const c=best(s,p,paths(s,p),good);if(!c)return null;if(!c.d)return{there:true,moved:false};return step(s,p,c,max,out)};
const beside=b=>c=>Math.abs(c.x-b.x)<=1.02&&Math.abs(c.y-b.y)<=1.02&&Math.min(Math.abs(c.x-b.x),Math.abs(c.y-b.y))<.3;
const toBox=(s,p,list)=>{const at=paths(s,p);let c=null,w=null;for(const b of list){const d=best(s,p,at,beside(b));if(d&&(!c||d.d<c.d)){c=d;w=b}}return{c,w}};
/** Somebody with a job. It is always the same few rules, so that you can tell what comes next. */
function works(s,p,you,out){p.guard=0;const mine=on(s,p),max=pace(s,p);const close=s.dead.filter(z=>touch(s,p,z)&&(z.down||z.after));
if(p.hp<=2&&p.job!=='out'&&p.job!=='protect'){p.job='protect';say(p,'I’m hurt! Coming back.',out)}
if(mine.length>2&&!p.braced){p.guard=1;p.braced=1;out.push({t:'guard',id:p.id});return}p.braced=0;
const foes=hunting(s).filter(z=>far(z,p)<4.5&&sees(s,p,z));
const back=()=>{if(far(p,you)>1.7||!sees(s,p,you)){const w=walkTo(s,p,c=>Math.hypot(c.x-you.x,c.y-you.y)<1.6&&(roomOf(c)===roomOf(you)||roomOf(you)<0),max+.5,out);return!!(w&&w.moved)}return false};
const give=()=>{if(p.bag.length&&far(p,you)<2.2&&sees(s,p,you)){s.pack.push(...p.bag);out.push({t:'gives',id:p.id,n:p.bag.length});say(p,p.bag.includes('medicine')?'I got the medicine!':`Found ${p.bag.length} thing${p.bag.length>1?'s':''}.`,out);p.bag=[]}};
const hitNear=()=>{if(!close.length)return false;const z=close.sort((a,b)=>(biting(s,b)===you)-(biting(s,a)===you)||sure(p,b)-sure(p,a)||a.hp-b.hp)[0];if(!z.down&&z.k!=='big'&&biting(s,z)===you&&on(s,you).length>1)shove(s,p,z,out);else strike(s,p,z,out);return true};
if(p.job==='search'){if(foes.length>1){if(!p.scared)say(p,'Too many! Coming to you!',out);p.scared=4}else if(p.scared)p.scared--;
if(p.scared){if(mine.length&&max<1.5&&hitNear())return;if(!back()&&hitNear())return;give();return}
if(hitNear())return;if(foes.length){const w=walkTo(s,p,c=>touch(s,c,foes[0])&&c.d<=GO,max,out);if(w)strike(s,p,foes[0],out);if(w)return}
if(p.bag.length>=4||p.done){if(!back()){give();if(!p.bag.length&&far(p,you)<2.2){p.job='protect';p.done=0}}return}
const{c,w}=toBox(s,p,s.boxes.filter(b=>b.left&&s.seen.includes(b.room)&&b.k!==s.busy));if(c){let there=!c.d;if(c.d)there=step(s,p,c,max,out).there;if(there){face(p,w.x,w.y);out.push({t:'rummage',id:p.id,x:w.x,y:w.y,k:w.k});w.left--;if(!w.left){if(w.has)p.bag.push(w.has);out.push({t:'find',id:p.id,x:w.x,y:w.y,item:w.has})}}return}
const at=paths(s,p);let door=null;MAP.forEach((r,y)=>[...r].forEach((k,x)=>{if(k==='D'&&!s.open.includes(y*L+x)){const c=at.get(key(x,y));if(c&&(!door||c.d<door.d))door=c}}));if(door){step(s,p,door,max,out);return}
if(!p.done){p.done=1;say(p,'That’s all of it. Coming back.',out)}back();give();return}
if(p.job==='stay'){hitNear();give();return}
if(p.job==='out'){if(mine.length>1&&hitNear())return;const w=walkTo(s,p,c=>Math.hypot(c.x-2,c.y-15)<1.1,max+.5,out);if(!w||!w.moved)hitNear();give();return}
if(hitNear())return;const t=hunting(s).filter(z=>far(z,you)<3.6&&far(z,p)<4.5).sort((a,b)=>(biting(s,b)===you)-(biting(s,a)===you)||far(a,you)-far(b,you))[0];if(t){const w=walkTo(s,p,c=>touch(s,c,t)&&c.d<=GO,max,out);if(w){strike(s,p,t,out);return}}back();give()}
/** The dead: slow, and not clever. Only one that had hold of somebody when you chose can bite. */
function deadTurn(s,had,out){const F=new Map,field=q=>{const k=key(q.x,q.y);if(!F.has(k))F.set(k,flood({x:Math.round(q.x/Q)*Q,y:Math.round(q.y/Q)*Q},30,(x,y)=>!wall(x,y,.24)&&!shutAt(s,x,y)));return F.get(k)};
for(const z of s.dead.slice().sort((a,b)=>Math.min(...team(s).map(p=>far(p,a)),99)-Math.min(...team(s).map(p=>far(p,b)),99))){if(!team(s).length)break;if(z.down){z.down--;if(!z.down)out.push({t:'rise',id:z.id});continue}if(z.woke){z.woke=0;continue}
if(z.after&&!up(s.people.find(q=>q.id===z.after))){z.after=null;z.to=null}
if(z.fool){z.fool--;if(!z.fool)z.to=null}else if(z.after||z.to){const seen=team(s).filter(p=>far(p,z)<8&&sees(s,z,p)&&(!s.hid||far(p,z)<1.8)).sort((a,b)=>far(a,z)-far(b,z))[0];if(seen){if(z.after!==seen.id&&!(z.after&&touch(s,z,s.people.find(p=>p.id===z.after)))){if(!z.after)out.push({t:'notice',id:z.id});z.after=seen.id}z.to=null;z.lost=0;z.last={x:seen.x,y:seen.y}}else if(z.after&&++z.lost>4){z.after=null;z.to=null;z.lost=0;out.push({t:'lost',id:z.id})}}
const p=biting(s,z);if(p){face(z,p.x,p.y);if(!had.includes(z.id))continue;out.push({t:'lunge',id:z.id,x:p.x,y:p.y});if(p.guard){out.push({t:'block',id:p.id});if(p.guard===1){p.guard=2;drop(s,z,1,out)}}else{const n=KINDS[z.k].bite;p.hp=Math.max(0,p.hp-n);s.hurt+=p.id==='you'?n:0;out.push({t:'bite',id:p.id,n,down:p.hp<=0})}continue}
const goal=z.fool?z.to:z.after?(z.lost?z.last:s.people.find(q=>q.id===z.after)):z.to;if(!goal)continue;const f=field(goal),here=f.get(key(z.x,z.y))?.d??99;if(z.to&&here<1.3){if(!z.fool)z.to=null;continue}
const at=flood(z,KINDS[z.k].go,(x,y)=>!wall(x,y,.24)&&!shutAt(s,x,y)&&!s.dead.some(q=>q!==z&&near(q,x,y,q.down?.25:.5))&&!s.people.some(q=>up(q)&&near(q,x,y,.7)));let c=null,v=here-.1;for(const q of at.values()){const d=f.get(key(q.x,q.y))?.d;if(d!=null&&d<v){v=d;c=q}}
if(c&&c.d){const w=trail(c);out.push({t:'walk',id:z.id,dead:1,path:[{x:z.x,y:z.y},...w]});z.x=c.x;z.y=c.y;face(z,goal.x,goal.y)}}
/* One that is after somebody takes along whoever stands right beside it. */
for(const z of s.dead)if(!z.after&&!z.to&&!z.down&&!z.fool){const q=s.dead.find(q=>q!==z&&q.after&&!q.lost&&!q.down&&far(q,z)<1.3);if(q){const p=s.people.find(p=>p.id===q.after);z.to={x:p.x,y:p.y}}}
for(const z of s.dead)if(!z.after&&!z.down&&!z.fool){const p=team(s).filter(p=>sees(s,z,p)&&(far(z,p)<.95||!s.hid&&far(z,p)<5.5&&!behind(p,z)&&(z.fx*(p.x-z.x)+z.fy*(p.y-z.y))/(far(z,p)||1)>.4)).sort((a,b)=>far(a,z)-far(b,z))[0];if(p){z.after=p.id;z.to=null;z.lost=0;face(z,p.x,p.y);out.push({t:'notice',id:z.id})}}
for(const t of s.due.filter(t=>t.t<=s.turn)){s.due.splice(s.due.indexOf(t),1);const ds=[];MAP.forEach((r,y)=>[...r].forEach((c,x)=>{if('WE'.includes(c)&&!team(s).some(p=>near(p,x,y,6)))ds.push({x,y})}));ds.sort((a,b)=>far(a,t)-far(b,t));const d=ds[0];if(!d)continue;let n=t.n;for(let r=0;r<3&&n;r+=.5)for(let a=0;a<8&&n;a++){const x=Math.round((d.x+Math.cos(a*.785)*r)/Q)*Q,y=Math.round((d.y+Math.sin(a*.785)*r)/Q)*Q;if(wall(x,y,.24)||x<0||y<0||x>L-1||y>H-1||s.dead.some(z=>near(z,x,y,.6))||s.people.some(p=>near(p,x,y,1)))continue;const z={id:s.ids++,k:'slow',hp:2,x,y,fx:0,fy:1,down:0,after:null,to:{x:t.x,y:t.y},fool:0,lost:0};face(z,t.x,t.y);s.dead.push(z);out.push({t:'come',id:z.id});n--}}}
/** One turn. The order goes on until it is done, or until something happens. */
function turn(s,o){const out=[],p=me(s),m=pal(s);if(s.over)return{out,stop:'over'};s.turn++;s.made=0;s.hid=o.do==='hide';s.busy=null;p.guard=0;const had=s.dead.filter(z=>biting(s,z)).map(z=>z.id),before=inView(s).map(z=>z.id),health=s.people.map(q=>q.hp);let done=true;const max=pace(s,p);
const turned=c=>{const back=o.togo!==undefined&&c.d>o.togo+(o.z?3:1);o.togo=Math.max(0,c.d-max);return back};
const go=good=>{const c=best(s,p,paths(s,p),good);if(!c)return null;if(!c.d)return{there:true};if(!max||turned(c))return null;return step(s,p,c,max,out)};
const z=o.z!=null&&s.dead.find(q=>q.id===o.z);
if(o.do==='go'){let c=null;for(const q of paths(s,p).values()){if(!stands(s,p,q))continue;const v=Math.hypot(q.x-o.x,q.y-o.y);if(!c||v<c.v)c={...q,v}}const w=c&&c.d&&max&&!turned(c)?step(s,p,c,max,out):null;done=!w||!w.moved||w.there}
else if((o.do==='hit'||o.do==='shove'||o.do==='special')&&z){let ok=touch(s,p,z);if(!ok){const w=go(c=>touch(s,c,z));if(w&&w.moved){done=false;ok=touch(s,p,z)}}if(ok){o.do==='hit'?strike(s,p,z,out):o.do==='shove'?shove(s,p,z,out):special(s,p,z,out);done=true}}
else if(o.do==='guard'){p.guard=1;p.en--;out.push({t:'guard',id:p.id})}
else if(o.do==='throw'){s.bottles--;out.push({t:'throwing',id:p.id,x:o.x,y:o.y});s.noise+=2;s.made=1;out.push({t:'noise',id:null,x:o.x,y:o.y,n:4,to:Math.min(LOUD,s.noise)});for(const q of s.dead)if(!q.down&&far(q,o)<8&&!(had.includes(q.id)&&biting(s,q))){q.fool=5;q.to={x:o.x,y:o.y};q.after=null}}
else if(o.do==='search'){const{c,w}=toBox(s,p,s.boxes.filter(b=>b.left&&(o.k!=null?b.k===o.k:b.room===o.room)));if(c){s.busy=w.k;let ok=!c.d;done=false;if(c.d){if(o.k2!==w.k)o.togo=undefined;o.k2=w.k;const r=!max||turned(c)?{moved:false}:step(s,p,c,max,out);ok=r.there&&c.d<1;done=!r.moved}if(ok){face(p,w.x,w.y);out.push({t:'rummage',id:p.id,x:w.x,y:w.y,k:w.k});w.left--;if(!w.left){w.has&&s.pack.push(w.has);out.push({t:'find',id:p.id,x:w.x,y:w.y,item:w.has});done=o.k!=null}else done=false}}}
else if(o.do==='meet'){const w=go(c=>Math.hypot(c.x-m.x,c.y-m.y)<1.5);if(w){if(far(p,m)<1.55){face(m,p.x,p.y);if(!m.with){m.with=true;out.push({t:'joins',id:m.id})}else{o.n=(o.n||0)+1;out.push({t:'rummage',id:p.id,x:m.x,y:m.y});if(o.n>1){m.hp=2;out.push({t:'helped',id:m.id})}else done=false}}else done=!w.moved}}
else if(o.do==='leave'){const w=go(c=>cell(Math.round(c.x),Math.round(c.y))==='E');if(w){done=!w.moved;if(cell(Math.round(p.x),Math.round(p.y))==='E'){done=true;s.over='out';s.left=m.with&&up(m)&&far(m,p)>4;if(m.with&&up(m)&&!s.left)s.pack.push(...m.bag);out.push({t:'out'})}}}
else if(o.do==='patch'){const w=team(s).filter(q=>q===p||far(q,p)<2.5).sort((a,b)=>a.hp/a.max-b.hp/b.max)[0],i=s.pack.indexOf('bandage');if(i>=0){s.pack.splice(i,1);w.hp=Math.min(w.max,w.hp+4);out.push({t:'heal',id:w.id,n:4})}}
else if(o.do==='hide')done=s.noise<=0&&!s.due.length&&!(m.with&&up(m)&&m.job==='search');
if(!s.over&&m.with&&up(m))works(s,m,p,out);
if(!s.over)deadTurn(s,had,out);look(s,out);
if(!s.made)s.noise=Math.max(0,s.noise-(s.hid?3:1));
if(!hunting(s).length){if(++s.quiet%4===0)for(const q of team(s))q.en=Math.min(q.maxEn,q.en+1)}else s.quiet=0;
if(!up(p)){s.over='dead';out.push({t:'over'})}
const now=inView(s),stop=s.over?'over':s.people.some((q,i)=>q.hp<health[i])?'hurt':o.z==null&&out.some(e=>e.t==='notice'&&now.some(z=>z.id===e.id))?'seen':now.some(z=>!before.includes(z.id)&&!s.known.includes(z.id))?'new':s.dead.some(z=>biting(s,z)===p)||s.dead.some(z=>biting(s,z)&&!had.includes(z.id))?'caught':o.do==='hide'&&out.some(e=>e.t==='gives')?'done':null;
for(const z of now)if(!s.known.includes(z.id))s.known.push(z.id);return{out,stop:stop||(done?'done':null)}}
if(typeof module!=='undefined')module.exports={MAP,H,L,Q,BOX,NAMES,KINDS,WHO,JOBS,LOUD,ODDS,ROOM,start,turn,up,team,on,biting,inView,hunting,fights,sure,touch,far,sees,roomOf,cell,shutAt,paths,near,key,pace};
