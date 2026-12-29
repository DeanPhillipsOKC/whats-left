// The rules of the fight, apart from the screen, so that a script can play them too. Nothing here is random.
const REACH=3,NOISE=4;
const KINDS={slow:{n:'Shambler',hp:3,go:2,bite:1},fast:{n:'Runner',hp:2,go:4,bite:1},big:{n:'Big one',hp:6,go:1,bite:2}};
const MOVES={strike:{n:'Strike'},shove:{n:'Shove'},hold:{n:'Hold'},guard:{n:'Guard'},shoot:{n:'Shoot'}};
const WHO={you:{name:'You',hp:4,hit:1,arm:'knife',can:['strike','shove','hold','guard']},mara:{name:'Mara',hp:4,hit:2,arm:'bat',loud:1,can:['strike','shove','shoot','guard'],shots:2},pete:{name:'Pete',hp:3,hit:1,arm:'driver',can:['strike','shove','hold','guard']}};
// # wall, T table, C counter, S shelf, B booth, D door, y m p people, digits are the dead (see list), * what you came for
const LEVELS=[
{name:'The diner',goal:'Stop all of them.',map:['#######','#..C..D','#..4..#','#.T.1.#','#...T.#','#2..5.#','#..3..#','#y.m..#','###D###'],dead:[['slow',0,-1],['slow',1,0],['slow',0,1],['slow',0,1],['slow',-1,0]],win:'clear'},
{name:'The pharmacy',goal:'Get the medicine, then get both of you out.',map:['#######','#*S.S6#','#.S1S.#','#5S.S.D','#2....#','#..T..#','#.3.4.#','#ym...#','#D#####'],dead:[['slow',0,1],['slow',1,0],['slow',0,1],['fast',-1,0],['slow',0,1],['fast',0,1]],win:'fetch',exit:[1,8],come:[3,5,7]},
{name:'Pete',goal:'Pete is stuck in the back. Get all three out.',map:['#######','#p#..CD','#.#.1.#','#..2..#','##.####','#.....#','#3T.4.#','#..ym.#','###D###'],dead:[['slow',-1,0],['big',-1,0],['slow',1,0],['fast',0,1]],win:'out',exit:[3,8],come:[3,5,7,9]}];
const D8=[[1,0],[0,1],[-1,0],[0,-1],[1,1],[-1,1],[-1,-1],[1,-1]],key=(x,y)=>x+','+y,near=(a,b)=>Math.max(Math.abs(a.x-b.x),Math.abs(a.y-b.y));
function start(n){const L=LEVELS[n],s={n,turn:1,noise:0,people:[],dead:[],doors:[],item:null,got:0,over:null,ids:0,due:0,out:[]};L.map.forEach((r,y)=>[...r].forEach((ch,x)=>{if(ch==='D')s.doors.push({x,y});if(ch==='*')s.item={x,y};const w={y:'you',m:'mara',p:'pete'}[ch];if(w)s.people.push({id:w,x,y,...WHO[w],max:WHO[w].hp,ap:w==='pete'?0:2,guard:0,hold:null,fx:0,fy:w==='pete'?1:-1,met:w!=='pete'});if(/\d/.test(ch)){const[k,fx,fy]=L.dead[ch-1];s.dead.push({id:s.ids++,k,x,y,hp:KINDS[k].hp,fx,fy,down:0,held:null,after:null})}}));
s.people.sort((a,b)=>Object.keys(WHO).indexOf(a.id)-Object.keys(WHO).indexOf(b.id));aim(s);return s}
const cell=(s,x,y)=>(LEVELS[s.n].map[y]||'')[x]||'#',solid=(s,x,y)=>{const c=cell(s,x,y);return'#TCSB'.includes(c)||c==='*'},up=p=>p.hp>0&&!p.gone,active=s=>s.people.filter(p=>up(p)&&p.met),who=(s,x,y)=>s.people.find(p=>up(p)&&p.x===x&&p.y===y),what=(s,x,y)=>s.dead.find(z=>z.x===x&&z.y===y),free=(s,x,y)=>!solid(s,x,y)&&!who(s,x,y)&&!what(s,x,y);
/** Diagonal steps never cut a corner. */
const step=(s,x,y,dx,dy)=>!dx||!dy||!solid(s,x+dx,y)&&!solid(s,x,y+dy);
function flood(s,x,y,max,ok){const at={[key(x,y)]:{x,y,d:0,from:null}},q=[at[key(x,y)]];while(q.length){const c=q.shift();if(c.d>=max)continue;for(const[dx,dy]of D8){const nx=c.x+dx,ny=c.y+dy,k=key(nx,ny);if(at[k]||!ok(nx,ny)||!step(s,c.x,c.y,dx,dy))continue;at[k]={x:nx,y:ny,d:c.d+1,from:c};q.push(at[k])}}return at}
const trail=c=>{const o=[];while(c&&c.from){o.unshift({x:c.x,y:c.y});c=c.from}return o};
/** One that is after you and next to you has you: getting away takes both actions. */
const caught=(s,p)=>s.dead.some(z=>biting(s,z)===p&&z.held!==p.id),biting=(s,z)=>{if(z.down||z.held||!z.after)return null;const p=s.people.find(q=>q.id===z.after);return p&&up(p)&&near(p,z)===1&&step(s,z.x,z.y,p.x-z.x,p.y-z.y)?p:null};
const reach=(s,p)=>p.ap<(caught(s,p)?2:1)?{}:flood(s,p.x,p.y,REACH,(x,y)=>free(s,x,y)&&(cell(s,x,y)!=='D'||isExit(s,x,y)));
const isExit=(s,x,y)=>{const e=LEVELS[s.n].exit;return!!e&&e[0]===x&&e[1]===y};
const behind=(p,z)=>{const dx=z.x-p.x,dy=z.y-p.y;return(dx*z.fx+dy*z.fy)/(Math.hypot(dx,dy)*Math.hypot(z.fx,z.fy)||1)>.6};
/** One idea carries the whole fight: whoever is open dies from one blow. */
const open=(s,p,z)=>z.down?'on the floor':z.held&&z.held!==p.id?'held':z.after!==p.id&&behind(p,z)?'from behind':'';
const face=(p,x,y)=>{const dx=Math.sign(x-p.x),dy=Math.sign(y-p.y);if(dx||dy){p.fx=dx;p.fy=dy}};
const line=(s,p,z)=>{const n=Math.max(Math.abs(z.x-p.x),Math.abs(z.y-p.y))*4;for(let i=1;i<n;i++){const x=Math.round(p.x+(z.x-p.x)*i/n),y=Math.round(p.y+(z.y-p.y)*i/n);if(x===p.x&&y===p.y||x===z.x&&y===z.y)continue;if('#S'.includes(cell(s,x,y))||who(s,x,y)||what(s,x,y))return false}return true};
/** What a move would do to this one, in the words that the button shows. no: why it can't. */
function look(s,p,m,z){if(p.ap<1)return{no:'Nothing left'};if(m==='guard')return{t:p.guard?'Ready':'Throws one off',no:p.guard?'Ready':''};if(!z)return{no:m==='shoot'?`${p.shots} left`:'Nobody near'};const n=near(p,z),o=open(s,p,z),K=KINDS[z.k];
if(m==='shoot')return p.shots<1?{no:'Empty'}:!line(s,p,z)?{no:'No clear shot'}:{t:K.hp>4&&z.hp>4?`Health ${z.hp} to ${z.hp-4}`:'Kills it',dmg:4,loud:3};
if(n>1||!step(s,p.x,p.y,z.x-p.x,z.y-p.y))return{no:'Too far'};
if(m==='strike'){const d=o?(z.k==='big'?4:9):p.hit;return{t:d>=z.hp?(o?`Kills it, ${o}`:'Kills it'):`Health ${z.hp} to ${z.hp-d}`,dmg:d,loud:p.loud||0,o}}
if(m==='hold')return p.hold===z.id?{no:'You have it'}:z.down?{no:'On the floor'}:{t:'It can’t bite'};
if(m==='shove'){if(z.k==='big')return{no:'Too heavy'};if(z.down)return{no:'On the floor'};const x=2*z.x-p.x,y=2*z.y-p.y,q=what(s,x,y);if(who(s,x,y))return{no:'Somebody’s there'};if(q)return{t:q.k==='big'?'It falls':'Both fall',fall:1,both:q.k!=='big'&&!q.down};if(solid(s,x,y)||cell(s,x,y)==='D'||!step(s,z.x,z.y,x-z.x,y-z.y))return{t:'It falls',fall:1};return{t:'One step back',x,y}}}
const drop=z=>{z.down=1;z.held=null};
function letGo(s,p){if(p.hold!=null){const z=s.dead.find(q=>q.id===p.hold);if(z)z.held=null;p.hold=null}}
function loud(s,n,out){if(!n)return;s.noise+=n;if(s.noise>=NOISE){s.noise-=NOISE;s.due++;out.push({t:'heard'})}}
function hurt(s,z,d,out){z.hp-=d;out.push({t:'hit',id:z.id,x:z.x,y:z.y,d,dies:z.hp<=0});if(z.hp<=0){s.people.forEach(p=>{if(p.hold===z.id)p.hold=null});s.dead=s.dead.filter(q=>q!==z);return true}}
/** One thing that somebody does. Returns what happened, in order, for the screen to show. */
function act(s,id,m,o={}){const p=s.people.find(q=>q.id===id),out=[];if(!p||!up(p)||p.ap<1||s.over)return out;
if(m==='walk'){const c=reach(s,p)[key(o.x,o.y)];if(!c||!c.d)return out;const path=trail(c);letGo(s,p);p.guard=0;const b=path.length>1?path[path.length-2]:{x:p.x,y:p.y};p.fx=Math.sign(o.x-b.x);p.fy=Math.sign(o.y-b.y);out.push({t:'walk',id,path:[{x:p.x,y:p.y},...path]});const cost=caught(s,p)?2:1;p.x=o.x;p.y=o.y;p.ap-=cost;
if(s.item&&!s.got&&near(p,s.item)<=1){s.got=1;out.push({t:'got',id})}for(const q of s.people)if(!q.met&&active(s).some(a=>near(a,q)<=1)){q.met=true;q.ap=1;out.push({t:'met',id:q.id})}
if(isExit(s,p.x,p.y)&&mayLeave(s)){p.gone=1;p.ap=0;out.push({t:'left',id})}}
else{const z=o.z!=null?s.dead.find(q=>q.id===o.z):null,l=look(s,p,m,z);if(l.no)return out;if(m!=='hold')letGo(s,p);p.guard=0;if(z)face(p,z.x,z.y);p.ap--;out.push({t:m,id,z:z&&z.id,x:z&&z.x,y:z&&z.y});
if(m==='guard')p.guard=1;if(m==='shoot')p.shots--;if(l.dmg)hurt(s,z,l.dmg,out);
if(m==='shove'){z.held=null;s.people.forEach(q=>{if(q.hold===z.id)q.hold=null});if(l.fall){const q=what(s,2*z.x-p.x,2*z.y-p.y);drop(z);out.push({t:'fall',id:z.id});if(l.both&&q){s.people.forEach(a=>{if(a.hold===q.id)a.hold=null});drop(q);out.push({t:'fall',id:q.id})}}else{out.push({t:'push',id:z.id,x:l.x,y:l.y});z.x=l.x;z.y=l.y}}
if(m==='hold'){letGo(s,p);p.hold=z.id;z.held=p.id}loud(s,l.loud||0,out)}
aim(s);done(s,out);return out}
const mayLeave=s=>LEVELS[s.n].win==='fetch'?s.got:s.people.every(p=>p.met||!up(p));
/** Each of the dead is after the nearest one it can see, and keeps its eyes there. At the start they haven't noticed anybody. */
function aim(s,all){for(const z of s.dead){const L=active(s),t=L.find(p=>p.id===z.after);if(all||z.after&&!t){const q=L.slice().sort((a,b)=>near(a,z)-near(b,z)||(a.id===z.after?-1:b.id===z.after?1:0)||Math.abs(a.x-z.x)+Math.abs(a.y-z.y)-Math.abs(b.x-z.x)-Math.abs(b.y-z.y))[0];z.after=q?q.id:null}const q=L.find(p=>p.id===z.after);if(q&&!z.down)face(z,q.x,q.y)}}
/** The dead take their turn, one after the other, in the order in which they came. */
function pass(s){const out=[];if(s.over)return out;for(const z of s.dead.slice()){if(!s.dead.includes(z))continue;if(z.down){z.down--;out.push({t:'rise',id:z.id});continue}if(z.held){out.push({t:'struggle',id:z.id});continue}
const p=biting(s,z);if(p){out.push({t:'lunge',id:z.id,x:p.x,y:p.y});if(p.guard){p.guard=0;face(p,z.x,z.y);if(z.k==='big')out.push({t:'block',id:p.id});else{z.down=2;out.push({t:'throw',id:p.id,z:z.id},{t:'fall',id:z.id})}}else{p.hp-=KINDS[z.k].bite;out.push({t:'bite',id:p.id,d:KINDS[z.k].bite,down:p.hp<=0});if(p.hp<=0){letGo(s,p);aim(s)}}continue}
const L=active(s);if(!L.length)break;const at=flood(s,z.x,z.y,30,(x,y)=>free(s,x,y)),goal=Object.values(at).filter(c=>L.some(p=>(near(p,z)<2?p.id===z.after:1)&&near(p,c)===1&&step(s,c.x,c.y,p.x-c.x,p.y-c.y))).sort((a,b)=>a.d-b.d||a.y-b.y||a.x-b.x)[0];let path=goal?trail(goal):[];if(!goal){const c=Object.values(at).sort((a,b)=>Math.min(...L.map(p=>near(p,a)))-Math.min(...L.map(p=>near(p,b)))||a.d-b.d)[0];path=trail(c)}path=path.slice(0,KINDS[z.k].go);if(path.length){const e=path[path.length-1],b=path.length>1?path[path.length-2]:{x:z.x,y:z.y};z.fx=Math.sign(e.x-b.x);z.fy=Math.sign(e.y-b.y);out.push({t:'walk',id:z.id,dead:1,path:[{x:z.x,y:z.y},...path]});z.x=e.x;z.y=e.y}}
s.dead.forEach(z=>{if(z.down===2)z.down=1;if(z.held){z.held=null}});s.people.forEach(p=>{p.hold=null;p.guard=0;p.ap=up(p)&&p.met?2:0});s.turn++;
const L=LEVELS[s.n],want=s.due+(L.come&&L.come.includes(s.turn)?1:0);s.due=0;for(let i=0;i<want;i++){const d=s.doors.filter(d=>free(s,d.x,d.y)&&!isExit(s,d.x,d.y))[0]||s.doors.filter(d=>free(s,d.x,d.y))[0];if(!d){s.due++;continue}const z={id:s.ids++,k:'slow',x:d.x,y:d.y,hp:3,fx:0,fy:0,down:0,held:null,after:null};const t=active(s)[0]||{x:3,y:4};face(z,t.x,t.y);s.dead.push(z);out.push({t:'come',id:z.id})}
aim(s,1);done(s,out);return out}
/** Will somebody come through a door when this turn ends? */
const coming=s=>s.due+((LEVELS[s.n].come||[]).includes(s.turn+1)?1:0);
function done(s,out){if(s.over)return;const L=LEVELS[s.n],alive=s.people.filter(p=>p.hp>0);if(!s.people.some(p=>up(p)&&p.met)&&!s.people.some(p=>p.gone))s.over='lost';else if(L.win==='clear'){if(!s.dead.length&&!s.due)s.over='won'}else if(!active(s).length)s.over=s.people.some(p=>p.gone)?'won':'lost';if(s.over)out.push({t:'over',how:s.over})}
const copy=s=>JSON.parse(JSON.stringify(s));
/** What happens if the turn ends now. Exact, because nothing is random. */
const ahead=s=>{const c=copy(s),out=pass(c);return{out,hurt:s.people.map(p=>Math.max(0,p.hp-c.people.find(q=>q.id===p.id).hp)),to:Object.fromEntries(c.dead.map(z=>[z.id,{x:z.x,y:z.y}]))}};
if(typeof module!=='undefined')module.exports={LEVELS,KINDS,MOVES,WHO,NOISE,start,act,pass,reach,look,active,copy,ahead,near,up,coming,caught,biting,free,cell,solid,open,isExit,mayLeave,step,key};
