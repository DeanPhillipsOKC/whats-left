// A fight in which everybody walks freely. Distances are in steps; one step is about as wide as a person's reach. No squares.
// Positions sit on a very fine lattice (a quarter of a step), so that the same moves always give the same fight.
const REACH=3,TOUCH=1.200,NOISE=4,Q=.250,ODDS={strike:75,shove:85,shoot:85};
const KINDS={slow:{n:'Shambler',hp:3,go:2,bite:1},fast:{n:'Runner',hp:2,go:4,bite:1},big:{n:'Big one',hp:6,go:1.250,bite:2}};
const WHO={you:{name:'You',hp:4,hit:1,arm:'knife',can:['strike','shove','hold','guard','shout']},mara:{name:'Mara',hp:4,hit:2,arm:'bat',loud:1,can:['strike','shove','shoot','guard','shout'],shots:2}};
// # wall, T table, C counter, S shelf, D door, y m people, digits are the dead, * what you came for
const LEVELS=[
{name:'The diner',goal:'Stop all of them.',win:'clear',map:['#######','#4.C..D','#....5#','#.T...#','#....1#','#2..T.#','#.....#','#.ym.3#','###D###'],dead:[['slow',0,-1],['slow',1,0],['slow',0,1],['slow',0,1],['slow',-1,0]],come:[5]},
{name:'The pharmacy',goal:'Get the medicine, then get both of you out.',win:'fetch',exit:[1,8],map:['#######','#*S.S6#','#.S1S.#','#5S.S.D','#2....#','#..T..#','#.3.4.#','#ym...#','#D#####'],dead:[['slow',0,1],['slow',1,0],['slow',0,1],['fast',-1,0],['slow',0,1],['big',0,1]],come:[4,7]}];
const roll=(s,p)=>{s.r=(s.r+0x6D2B79F5)|0;let t=Math.imul(s.r^s.r>>>15,1|s.r);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296*100<p};
const cell=(s,x,y)=>(LEVELS[s.n].map[y]||'')[x]||'#',hard=(s,x,y)=>'#TCS*'.includes(cell(s,x,y)),far=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y),snap=v=>Math.round(v/Q)*Q;
/** Is there room for a body here? r is how much room it needs from walls and furniture. */
const wall=(s,x,y,r=.270)=>{for(let i=Math.floor(x-r+.5);i<=Math.floor(x+r+.499);i++)for(let j=Math.floor(y-r+.5);j<=Math.floor(y+r+.499);j++)if(hard(s,i,j))return true;return false};
const up=p=>p.hp>0&&!p.gone,active=s=>s.people.filter(up),bodies=s=>[...active(s),...s.dead];
const isExit=(s,x,y)=>{const e=LEVELS[s.n].exit;return!!e&&Math.round(x)===e[0]&&Math.round(y)===e[1]},door=(s,x,y)=>cell(s,Math.round(x),Math.round(y))==='D';
const free=(s,x,y,me)=>!wall(s,x,y)&&!bodies(s).some(b=>b!==me&&(b.x-x)**2+(b.y-y)**2<.550);
/** Close enough to touch, with nothing in between. */
const touch=(s,a,b)=>{if(far(a,b)>TOUCH)return false;for(const k of[.3,.5,.7])if(hard(s,Math.round(a.x+(b.x-a.x)*k),Math.round(a.y+(b.y-a.y)*k)))return false;return true};
function start(n,seed=1){const L=LEVELS[n],s={r:seed|0,n,turn:1,noise:0,due:0,got:0,used:[],over:null,ids:0,people:[],dead:[],doors:[],item:null};L.map.forEach((r,y)=>[...r].forEach((ch,x)=>{if(ch==='D')s.doors.push({x,y});if(ch==='*')s.item={x,y};const w={y:'you',m:'mara'}[ch];if(w)s.people.push({id:w,x,y,...WHO[w],max:WHO[w].hp,ap:2,guard:0,hold:null,fx:0,fy:-1})}));
L.dead.forEach(([k,fx,fy],i)=>{const y=L.map.findIndex(r=>r.includes(i+1)),x=L.map[y].indexOf(i+1);s.dead.push({id:s.ids++,k,x,y,hp:KINDS[k].hp,fx,fy,down:0,held:null,after:null})});s.people.reverse().sort((a,b)=>a.id==='you'?-1:1);return s}
/** Everywhere that somebody can walk, with the shortest way. Diagonals count for what they are. */
function flood(s,me,max,ok){const h=[[0,Math.round(me.x/Q),Math.round(me.y/Q),null]],at=new Map,lim=max/Q*10+.1,room=new Map,can=(i,j)=>{const k=i*1000+j;let v=room.get(k);if(v===undefined)room.set(k,v=ok(i*Q,j*Q));return v};const push=e=>{let i=h.length;h.push(e);while(i){const p=i-1>>1;if(h[p][0]<=e[0])break;h[i]=h[p];i=p}h[i]=e},pop=()=>{const t=h[0],e=h.pop();if(h.length){let i=0;for(;;){let c=2*i+1;if(c>=h.length)break;if(c+1<h.length&&h[c+1][0]<h[c][0])c++;if(h[c][0]>=e[0])break;h[i]=h[c];i=c}h[i]=e}return t};
while(h.length){const[d,i,j,from]=pop(),k=i*1000+j;if(at.has(k))continue;const c={x:i*Q,y:j*Q,d:d*Q/10,from};at.set(k,c);for(let a=-1;a<2;a++)for(let b=-1;b<2;b++){if(!a&&!b)continue;const e=d+(a&&b?14:10);if(e>lim||at.has((i+a)*1000+j+b)||!can(i+a,j+b))continue;push([e,i+a,j+b,c])}}return at}
const trail=c=>{const o=[];while(c&&c.from){o.unshift({x:c.x,y:c.y});c=c.from}return o};
const biting=(s,z)=>{if(z.down||z.held||!z.after)return null;const p=s.people.find(q=>q.id===z.after);return p&&up(p)&&touch(s,z,p)?p:null},on=(s,p)=>s.dead.filter(z=>biting(s,z)===p),caught=(s,p)=>on(s,p).length>0;
const reach=(s,p)=>p.ap<(caught(s,p)?2:1)?new Map:flood(s,p,REACH,(x,y)=>free(s,x,y,p)&&(!door(s,x,y)||isExit(s,x,y)));
const spot=(r,x,y)=>r.get(Math.round(x/Q)*1000+Math.round(y/Q));
const behind=(p,z)=>{const dx=z.x-p.x,dy=z.y-p.y;return(dx*z.fx+dy*z.fy)/((Math.hypot(dx,dy)||1)*(Math.hypot(z.fx,z.fy)||1))>.550};
const open=(s,p,z)=>z.down?'on the floor':z.held&&z.held!==p.id?'held':z.after!==p.id&&behind(p,z)?'from behind':'';
const face=(p,x,y)=>{const d=Math.hypot(x-p.x,y-p.y);if(d>.010){p.fx=(x-p.x)/d;p.fy=(y-p.y)/d}};
const sight=(s,p,z)=>{const n=Math.ceil(far(p,z)*4);for(let i=1;i<n;i++){const x=p.x+(z.x-p.x)*i/n,y=p.y+(z.y-p.y)*i/n;if('#S'.includes(cell(s,Math.round(x),Math.round(y))))return false;if(bodies(s).some(b=>b!==p&&b!==z&&!b.down&&(b.x-x)**2+(b.y-y)**2<.100))return false}return true};
/** Where to stand to touch this one, by the shortest way. */
function beside(s,p,z,r){let best=null;for(const c of(r||reach(s,p)).values())if(c.d&&touch(s,c,z)&&(!best||c.d<best.d))best=c;return best}
function pushTo(s,p,z){const d=far(p,z)||1,ux=(z.x-p.x)/d,uy=(z.y-p.y)/d;let ok={x:z.x,y:z.y};for(let k=.250;k<=1.250;k+=.250){const x=snap(z.x+ux*k),y=snap(z.y+uy*k),b=bodies(s).find(b=>b!==z&&b!==p&&(b.x-x)**2+(b.y-y)**2<.500);if(b)return b.can?{man:1}:{fall:1,both:b,...ok};if(wall(s,x,y)||door(s,x,y))return{fall:1,...ok};ok={x,y}}return ok}
const things=(s,p)=>{for(let y=Math.floor(p.y)-1;y<=p.y+2;y++)for(let x=Math.floor(p.x)-1;x<=p.x+2;x++){const c=cell(s,x,y),k=x+','+y;if((c==='S'||c==='C'&&s.n===0)&&!s.used.includes(k)&&Math.hypot(x-p.x,y-p.y)<=1.350)return{c,x,y,k}}return null};
/** What a move does, in the words on the button. no: why it can't. ap: what it costs. walk: where to stand first. */
function look(s,p,m,z,r){if(p.ap<1)return{no:'Nothing left'};
if(m==='guard')return p.guard?{no:'Ready'}:{t:'Throws the next one off'};if(m==='shout')return s.dead.some(q=>q.after!==p.id&&!q.down&&!q.held)?{t:`They come for ${p.id==='you'?'you':'her'}`,loud:1}:{no:'All come already'};
if(m==='use'){const g=things(s,p);if(!g)return{no:''};const n=g.c==='C'?on(s,p):s.dead.filter(q=>!q.down&&Math.hypot(q.x-g.x,q.y-g.y)<=1.500);return n.length?{t:n.length>1?`${n.length} of them fall`:'It falls',who:n.map(q=>q.id),g,loud:g.c==='S'?2:0}:{no:g.c==='C'?'When one is on you':'Nobody near it',g}}
if(!z)return{no:'Pick one'};const K=KINDS[z.k];if(m==='shoot')return p.shots<1?{no:'Empty'}:!sight(s,p,z)?{no:'No clear shot'}:{t:z.hp>4?`Health ${z.hp} to ${z.hp-4}`:`Kills it, ${p.shots} left`,dmg:4,loud:3,p:z.down||z.held&&z.held!==p.id?100:ODDS.shoot};
let me=p,walk=null;if(!touch(s,p,z)){if(p.ap<2)return{no:'Too far'};if(caught(s,p))return{no:'One is on you'};walk=beside(s,p,z,r);if(!walk)return{no:'Too far'};me={...p,x:walk.x,y:walk.y}}const e={ap:walk?2:1,walk};
if(m==='strike'){const o=open(s,me,z),d=o?(z.k==='big'?4:9):p.hit;return{...e,t:d>=z.hp?`Kills it${o?', '+o:''}`:`Health ${z.hp} to ${z.hp-d}`,dmg:d,loud:p.loud||0,p:o?100:ODDS.strike}}
if(z.down)return{no:'On the floor'};if(m==='hold')return p.hold===z.id?{no:'You have it'}:{...e,t:'It can’t bite'};
if(m==='shove'){if(z.k==='big')return{no:'Too heavy'};const q=pushTo(s,me,z);if(q.man)return{no:'Somebody’s there'};return{...e,p:ODDS.shove,to:q,t:q.both?(q.both.k==='big'||q.both.down?'It falls':'Both fall'):q.fall?'It falls':'A step back'}}}
const loose=(s,z)=>{z.held=null;s.people.forEach(p=>{if(p.hold===z.id)p.hold=null})},letGo=(s,p)=>{if(p.hold!=null){const z=s.dead.find(q=>q.id===p.hold);if(z)z.held=null;p.hold=null}},drop=(s,z,out)=>{loose(s,z);z.down=1;out.push({t:'fall',id:z.id})};
function wound(s,z,d,out){z.hp-=d;out.push({t:'hit',id:z.id,x:z.x,y:z.y,d,dies:z.hp<=0});if(z.hp<=0){loose(s,z);s.dead=s.dead.filter(q=>q!==z)}}
function loud(s,n,out){if(!n)return;s.noise+=n;if(s.noise>=NOISE){s.noise-=NOISE;s.due++;out.push({t:'heard'})}}
function go(s,p,c,out){const path=trail(c),b=path.length>1?path[path.length-2]:p;letGo(s,p);p.guard=0;out.push({t:'walk',id:p.id,path:[{x:p.x,y:p.y},...path]});face({...p},0,0);const dx=c.x-b.x,dy=c.y-b.y;p.x=c.x;p.y=c.y;const l=Math.hypot(dx,dy)||1;p.fx=dx/l;p.fy=dy/l}
function act(s,id,m,o={}){const p=s.people.find(q=>q.id===id),out=[];if(!p||!up(p)||p.ap<1||s.over)return out;
if(m==='walk'){const cost=caught(s,p)?2:1,c=spot(reach(s,p),o.x,o.y);if(!c||!c.d)return out;go(s,p,c,out);p.ap-=cost;if(isExit(s,p.x,p.y)&&s.got){p.gone=1;p.ap=0;out.push({t:'left',id})}}
else{const z=o.z!=null?s.dead.find(q=>q.id===o.z):null,l=look(s,p,m,z);if(l.no!==undefined)return out;if(l.walk)go(s,p,l.walk,out);else if(m!=='hold')letGo(s,p);p.guard=0;p.ap-=l.ap||1;if(z)face(p,z.x,z.y);out.push({t:m,id,z:z?z.id:null,x:z?z.x:p.x,y:z?z.y:p.y,g:l.g});
if(m==='guard')p.guard=1;if(m==='shoot')p.shots--;const ok=!l.p||l.p>=100||roll(s,l.p);if(!ok)out.push({t:'miss',id,z:z.id,x:z.x,y:z.y});
if(ok&&l.dmg)wound(s,z,l.dmg,out);if(ok&&m==='shove'){const t=l.to;if(t.x!==z.x||t.y!==z.y){out.push({t:'push',id:z.id,x:t.x,y:t.y});z.x=t.x;z.y=t.y}if(t.fall){drop(s,z,out);if(t.both&&t.both.k!=='big'&&!t.both.down)drop(s,t.both,out)}else loose(s,z)}
if(m==='hold'){p.hold=z.id;z.held=p.id}if(m==='shout')s.dead.forEach(q=>{if(!q.down&&!q.held){q.after=p.id;q.called=1}});
if(m==='use'){s.used.push(l.g.k);l.who.forEach(i=>drop(s,s.dead.find(q=>q.id===i),out))}loud(s,l.loud||0,out)}
if(s.item&&!s.got&&up(p)&&far(p,s.item)<=1.400){s.got=1;out.push({t:'got',id})}watch(s);done(s,out);return out}
/** The dead keep their eyes on whoever they are after. */
const watch=s=>s.dead.forEach(z=>{const p=active(s).find(p=>p.id===z.after);if(p&&!z.down)face(z,p.x,p.y)});
const aim=s=>{const L=active(s);s.dead.forEach(z=>{if(z.called&&L.some(p=>p.id===z.after)){z.called=0;return}z.called=0;const q=L.slice().sort((a,b)=>far(a,z)-far(b,z)||(a.id===z.after?-1:1))[0];z.after=q?q.id:null});watch(s)};
/** The dead take their turn. */
function pass(s){const out=[];if(s.over)return out;const woke=new Set;s.dead.forEach(z=>{if(!z.after)woke.add(z.id);if(!z.after)z.after=(active(s).slice().sort((a,b)=>far(a,z)-far(b,z))[0]||{}).id});
for(const z of s.dead.slice()){if(z.down){z.down--;if(!z.down)out.push({t:'rise',id:z.id});continue}if(z.held){out.push({t:'struggle',id:z.id});continue}const p=biting(s,z);if(p&&woke.has(z.id)){face(z,p.x,p.y);out.push({t:'notice',id:z.id});continue}
if(p){out.push({t:'lunge',id:z.id,x:p.x,y:p.y});if(p.guard){p.guard=0;face(p,z.x,z.y);if(z.k==='big')out.push({t:'block',id:p.id});else{out.push({t:'throw',id:p.id});drop(s,z,out);z.down=2}}else{p.hp-=KINDS[z.k].bite;out.push({t:'bite',id:p.id,by:z.id,d:KINDS[z.k].bite,down:p.hp<=0});if(p.hp<=0)letGo(s,p)}continue}
let t=active(s).find(q=>q.id===z.after);if(!t){t=active(s).sort((a,b)=>far(a,z)-far(b,z))[0];if(!t)break;z.after=t.id}
const at=flood(s,z,14,(x,y)=>free(s,x,y,z));let c=null;for(const q of at.values())if(touch(s,q,t)&&(!c||q.d<c.d))c=q;if(!c)for(const q of at.values())if(!c||far(q,t)+q.d*.010<far(c,t)+c.d*.010)c=q;const path=[];let e=c;while(e&&e.d>KINDS[z.k].go+.010)e=e.from;if(e&&e.d){out.push({t:'walk',id:z.id,dead:1,path:[{x:z.x,y:z.y},...trail(e)]});z.x=e.x;z.y=e.y;face(z,t.x,t.y)}}
s.dead.forEach(z=>{if(z.down===2)z.down=1;z.held=null});s.people.forEach(p=>{p.hold=null;p.guard=0;p.ap=up(p)?2:0});s.turn++;
const want=s.due+((LEVELS[s.n].come||[]).includes(s.turn)?1:0);s.due=0;for(let i=0;i<want;i++){const d=s.doors.find(d=>!isExit(s,d.x,d.y)&&free(s,d.x,d.y));if(!d){s.due++;continue}const z={id:s.ids++,k:'slow',x:d.x,y:d.y,hp:3,fx:0,fy:1,down:0,held:null,after:null};s.dead.push(z);out.push({t:'come',id:z.id})}
aim(s);done(s,out);return out}
const coming=s=>s.due+((LEVELS[s.n].come||[]).includes(s.turn+1)?1:0);
function done(s,out){if(s.over)return;const gone=s.people.some(p=>p.gone);if(!active(s).length)s.over=gone?'won':'lost';else if(LEVELS[s.n].win==='clear'&&!s.dead.length&&!s.due)s.over='won';if(s.over)out.push({t:'over',how:s.over})}
const copy=s=>JSON.parse(JSON.stringify(s)),ahead=s=>{const c=copy(s);pass(c);return{hurt:s.people.map(p=>Math.max(0,p.hp-c.people.find(q=>q.id===p.id).hp)),to:Object.fromEntries(c.dead.map(z=>[z.id,{x:z.x,y:z.y}]))}};
if(typeof module!=='undefined')module.exports={LEVELS,KINDS,WHO,NOISE,TOUCH,start,act,pass,look,active,copy,ahead,up,on,caught,coming,reach,spot,touch,far,behind,open,biting,isExit,free,things,wall,cell};
