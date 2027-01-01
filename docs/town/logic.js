// The town, second try: neighborhoods, loot by container, tips that can be wrong, and nights away from home.
const DAY=10,HP=10,PACK=10,EMPTY=14;
const XS=[8.6,23.4],HOME={id:'home',k:'home',x:15.6,y:38.2,name:'Home',hood:'bend',zone:0,danger:0,floors:1};
const HOODS={bend:{n:'Willow Bend',danger:1,line:'The river goes around it on three sides. You know every yard.'},copper:{n:'Copper Square',danger:3,line:'Downtown. Nowhere are there more of them, and nowhere is there more to find.'},mercy:{n:'Mercy Hill',danger:2,line:'They all came to the hospital. They’re still there.'},iron:{n:'Ironside',danger:2,line:'Smokestacks, freight, and everything that’s heavy.'},orchard:{n:'Orchard Hollow',danger:2,line:'Open fields under the cliff. They see you from far away.'}};
const YS=[38.2,34.2,26.8,22.6,18.2,11.6,6.6];
const PLACES=[
['miller','bend','house','The Miller house',11.1,38.2],['nails','bend','hardware','Nails & More',20.4,38.2],['ruby','bend','diner','Ruby’s diner',11.2,34.2],['corner','bend','pharmacy','Corner pharmacy',15.7,34.2],['bell','bend','house','The Bell house',20.5,34.2],['anne','bend','church','St. Anne’s',6.5,34.2],
['store','copper','store','Hale’s department store',4,18.2,3],['office','copper','office','The Meridian',12.9,18.2,4],['bank','copper','bank','First Bank',4,22.6,3],['hotel','copper','hotel','Hotel Astor',13.1,22.6,4],['police','copper','police','Police station',4,26.8],['grill','copper','diner','Main Street Grill',13,26.8],
['mercy','mercy','clinic','Mercy Hospital',28.2,18.2,4],['lincoln','mercy','school','Lincoln School',18.6,22.6,2],['well','mercy','pharmacy','Wellness drugs',28.1,22.6],['trinity','mercy','church','Trinity church',18.5,26.8],['garage','mercy','house','The house with the garage',28.1,26.8],
['depot','iron','hardware','The depot',3.9,11.6],['mill','iron','hardware','The mill',13,11.6],['freight','iron','freight','The freight hall',4,6.6],['truck','iron','diner','Truck stop',13,6.6],
['farm','orchard','house','Hayes farm',28.2,11.6],['barn','orchard','barn','The red barn',18.5,11.6],['chapel','orchard','church','The old chapel',28.2,6.6],['light','orchard','house','The last house',18.7,6.6]
].map(([id,hood,k,name,x,y,floors=1])=>({id,hood,k,name,x,y,floors,danger:id==='mercy'||id==='light'?3:HOODS[hood].danger,zone:hood==='bend'?0:hood==='copper'||hood==='mercy'?1:2}));
const at=id=>id==='home'?HOME:PLACES.find(p=>p.id===id);
const KIND={house:'House',diner:'Diner',pharmacy:'Pharmacy',church:'Church',hardware:'Tools',school:'School',clinic:'Hospital',police:'Police',store:'Store',office:'Offices',bank:'Bank',hotel:'Hotel',freight:'Freight hall',barn:'Barn'};
// What can be searched. Loud ones pay better. c: common, u: uncommon, r: rare.
const BOX={
cupboard:{n:'Cupboard',c:['food','food','cloth'],u:['food','pills'],r:['Case of cans']},fridge:{n:'Fridge',c:['food','food'],u:['food'],r:['Case of cans']},counter:{n:'Counter',c:['food','food','scrap'],u:['bandage'],r:['Case of cans','Road atlas']},
dresser:{n:'Dresser',c:['cloth','cloth'],u:['bandage','bullets'],r:['Warm coat','Gym shoes']},desk:{n:'Desk',c:['pills','scrap'],u:['bullets'],r:['Road atlas','Headlamp']},shelf:{n:'Shelf',c:['scrap','food','cloth'],u:['nails','bandage'],r:['Headlamp','Seeds for winter']},
cabinet:{n:'Medicine cabinet',c:['bandage','pills'],u:['bandage','pills'],r:['Medicine','Doctor’s bag']},trolley:{n:'Hospital cart',c:['bandage','pills'],u:['bandage'],r:['Doctor’s bag','Surgeon’s book']},
tools:{n:'Tool chest',loud:1,c:['scrap','nails'],u:['nails','scrap'],r:['Crowbar','Fire axe','Tool chest']},crate:{n:'Crate',loud:1,c:['food','scrap'],u:['food','nails'],r:['Relief crate','Board armor','Seeds for winter']},locker:{n:'Locker',loud:1,c:['cloth','bullets'],u:['bullets','bandage'],r:['Baseball bat','Riot vest','Gym shoes']},safe:{n:'Gun safe',loud:1,c:['bullets','bullets'],u:['bullets'],r:['Shotgun','Riot vest']}};
const HAS={house:['cupboard','dresser','fridge','shelf'],diner:['fridge','counter','cupboard'],pharmacy:['cabinet','shelf','counter'],church:['cupboard','crate','shelf'],hardware:['tools','shelf','crate'],school:['locker','desk','cupboard'],clinic:['trolley','cabinet','desk'],police:['locker','desk','safe'],store:['shelf','dresser','crate'],office:['desk','desk','locker'],bank:['desk','locker','safe'],hotel:['dresser','fridge','dresser'],freight:['crate','crate','tools'],barn:['tools','crate','shelf']};
const UP={office:['desk','locker','safe'],bank:['locker','safe','desk'],hotel:['dresser','dresser','safe'],store:['crate','dresser','locker'],clinic:['trolley','cabinet','trolley'],school:['locker','desk','trolley']};
/** What makes a loud thing quiet. */
const QUIET={crate:'Crowbar',tools:'Crowbar'},quiet=(s,k)=>!BOX[k].loud?'':QUIET[k]&&(s.home.includes(QUIET[k])||s.pack.includes(QUIET[k]))?QUIET[k]:null;
const PARTS={frame:{n:'Frame'},chain:{n:'Chain'},wheel:{n:'Wheel'}},RARE=[...new Set(Object.values(BOX).flatMap(b=>b.r))],ARMS=['Baseball bat','Fire axe','Shotgun','Crowbar','Riot vest','Board armor'];
const roll=s=>{s.r=(s.r+0x6D2B79F5)|0;let t=Math.imul(s.r^s.r>>>15,1|s.r);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296},pick=(s,a)=>a[Math.floor(roll(s)*a.length)];
function start(seed=1){const s={r:seed|0,day:1,hour:0,hp:HP,food:3,scrap:0,home:[],pack:[],at:'home',in:{},until:{},been:{},parts:{},hid:{},tips:[],bike:false,lit:false,edge:false,over:null,met:[],opened:0,dry:0,eye:0,went:0,falls:0,away:0,nights:0,gate:2,rares:0};
s.liar=roll(s)<.5?'June':'Ray';const far=PLACES.filter(p=>p.zone>0&&p.id!=='light');for(const k in PARTS){let p;do p=pick(s,far);while(s.hid[p.id]);s.hid[p.id]=k}
return s}
function road(a,b){if(a.x===b.x&&a.y===b.y)return[a];if(a.y===b.y)return[a,b].map(p=>({x:p.x,y:p.y}));let r=null;for(const x of XS){const w=[a,{x,y:a.y},{x,y:b.y},b],l=length(w);if(!r||l<r.l)r={l,w}}return r.w.map(p=>({x:p.x,y:p.y}))}
const length=w=>w.reduce((t,p,i)=>i?t+Math.hypot(p.x-w[i-1].x,p.y-w[i-1].y):0,0);
/** Hours between neighborhoods. Inside one, the next door costs nothing. */
const FAR={'bend|copper':2,'bend|mercy':2,'bend|iron':3,'bend|orchard':3,'copper|mercy':1,'iron|orchard':1,'copper|iron':1,'mercy|orchard':1,'copper|orchard':2,'iron|mercy':2};
const hours=(s,a,b)=>{const p=at(a),q=at(b);if(a===b)return 0;if(p.hood===q.hood)return a==='home'||b==='home'?1:0;const h=FAR[[p.hood,q.hood].sort().join('|')];return s.bike?Math.max(1,h-1):h};
/** The floor you are on, with its three things to search. It is made when somebody first goes in. */
function inside(s,id){const p=at(id);if(!s.in[id])s.in[id]={floor:1,stir:0,floors:Array.from({length:p.floors},(_,f)=>{const L=(f&&UP[p.k]||HAS[p.k]).slice(),b=[];while(b.length<3){const k=L.splice(Math.floor(roll(s)*L.length),1)[0]||pick(s,HAS[p.k]);b.push({k,got:null})}if(!f&&p.danger>1&&p.floors===1&&!b.some(x=>BOX[x.k].loud)&&roll(s)<.45)b[2]={k:'safe',got:null};return b})};return s.in[id]}
const boxes=(s,id)=>inside(s,id).floors[inside(s,id).floor-1];
const empty=(s,id)=>!!s.until[id]||!!s.in[id]&&s.in[id].floors.every(f=>f.every(b=>b.got));
const tipsAt=(s,id)=>s.tips.filter(t=>t.place===id&&!t.done);
function facts(s,id){const p=at(id),go=hours(s,s.at,id),back=hours(s,id,'home');return{p,go,back,empty:empty(s,id),again:s.until[id]?s.until[id]-s.day:0,tips:tipsAt(s,id),room:DAY-s.hour-go-back}}
const EVENTS=[
{id:'smoke',t:'Smoke behind the trees. Somebody’s camp.',c:['Have a look','Go on'],line:['1 hour','']},
{id:'trunk',t:'A car in the ditch. The trunk is shut.',c:['Force it open','Leave it'],line:['Loud','']},
{id:'crowd',t:'A crowd of them is crossing the road.',c:['Wait','Run past'],line:['1 hour','They bite']},
{id:'bridge',t:'Somebody has blocked the road with cars. There’s a gap.',c:['Search the cars','Squeeze through'],line:['1 hour, loud','']}];
const WHO={June:{n:'June'},Ray:{n:'Ray'}};
/** Somebody tells you where something is. A liar mostly lies, and the other one is sometimes wrong. */
function tip(s,who){const want=Object.keys(PARTS).filter(k=>!s.parts[k]&&!s.pack.includes(k)&&!s.tips.some(t=>t.what===k&&!t.done));let what,place,right=roll(s)<(who===s.liar?.25:.85);if(!s.bike&&want.length&&roll(s)<.75){what=pick(s,want);const real=Object.keys(s.hid).find(p=>s.hid[p]===what);if(!real)return null;place=real}else{what=pick(s,RARE);const c=PLACES.filter(p=>p.zone>0&&p.id!=='light'&&!s.in[p.id]&&!s.until[p.id]&&!s.hid[p.id]);if(!c.length)return null;place=pick(s,c).id;if(right)s.hid[place]=what}
if(!right){const c=PLACES.filter(p=>p.zone>0&&p.id!=='light'&&!empty(s,p.id)&&p.id!==place&&s.hid[p.id]!==what);if(!c.length)return null;place=pick(s,c).id}
const t={who,what,place,right};s.tips.push(t);return t}
const say=t=>`“${PARTS[t.what]?'A bicycle '+PARTS[t.what].n.toLowerCase():/s$/.test(t.what)||t.what==='Medicine'?t.what:'A '+t.what.toLowerCase()}? I saw ${/s$/.test(t.what)?'some':'one'} at ${/^The |’s$/.test(at(t.place).name)?at(t.place).name.replace(/^The /,'the '):at(t.place).name}.”`.replace('I saw one at','I saw one at').replace(/“Medicine\? I saw one/,'“Medicine? I saw some');
const pass=(s,h)=>{s.hour+=h};
function go(s,to){if(s.over)return null;const from=s.at,w=road(at(from),at(to)),h=hours(s,from,to);s.trip={from,to,w,h};if(h&&s.hour+h>DAY){s.event={id:'dark',t:'It’s dark, and they’re on the road. You hear them before you see them.',c:['Fight through','Drop something loud'],line:['They bite',s.pack.length?'You lose 2 things':'You have nothing'],no:!s.pack.length};pass(s,h);return{w,h,event:s.event}}
const E=EVENTS.filter(e=>!s.met.includes(e.id));if(h>1&&s.day>1&&E.length&&roll(s)<.4){const e=pick(s,E);s.met.push(e.id);s.event=e;pass(s,h);return{w,h,event:e}}pass(s,h);return{w,h,...arrive(s)}}
function answer(s,i){const e=s.event;s.event=null;let t='';const take=(...a)=>{for(const x of a)if(s.pack.length<PACK)s.pack.push(x)};
if(e.id==='dark'){if(i===0){const n=2+Math.floor(roll(s)*3);s.hp-=n;t=`You get through. It costs you ${n} health.`}else{s.pack.splice(0,2);t='It lands somewhere in the dark, and they go after it.'}}
else if(e.id==='visit'){if(i===0){const n=roll(s)<.45?2:0;s.hp-=n;t=n?'The door holds, but not at once. 2 health.':'The door holds. In the morning they’re gone.'}else{s.hour=2;t='Out the back, in your socks. You start the day 2 hours late.'}}
else if(e.id==='friend'){if(i===0){const j=s.pack.indexOf('food');if(j>=0)s.pack.splice(j,1);else s.food--;const q=tip(s,e.who);t=q?`${e.who} eats, and then talks. ${say(q)}`:`${e.who} eats. “I’ve got nothing new for you.”`}else t=`${e.who} nods, and leaves.`}
else if(i===0){if(e.id==='smoke'){pass(s,1);take('food','food');t='Nobody is there. The beans are still warm. You take two cans.'}
if(e.id==='trunk'){if(roll(s)<.6){take('scrap','bandage');t='Tools, and a first aid kit.'}else{s.hp-=1;take('scrap');t='Tools. And one of them was under the car.'}}
if(e.id==='crowd'){pass(s,1);t='They pass. You counted forty.'}
if(e.id==='bridge'){pass(s,1);take('food','nails');if(roll(s)<.4){s.hp-=1;t='Food, and nails. One of them was still buckled in.'}else t='Food, and nails.'}}
else if(e.id==='crowd'){const n=1+Math.floor(roll(s)*2);s.hp-=n;t=`You make it. They got hold of you, ${n} health.`}else t='You go on.';
return{t,then:()=>s.trip?{w:s.trip.w,h:s.trip.h,...arrive(s)}:s.hp<=0?fell(s):{stay:true}}}
function fell(s){for(const k in PARTS)if(s.pack.includes(k))s.hid[s.at==='home'?s.trip.to==='home'?'grill':s.trip.to:s.at]=k;if(s.at!=='home'&&s.in[s.at])delete s.in[s.at];s.pack=[];s.at='home';s.hp=4;s.falls++;s.day++;s.hour=0;s.trip=null;s.away=0;s.food=Math.max(0,s.food-1);return{fell:true}}
function arrive(s){const to=s.trip.to;if(s.hp<=0)return fell(s);s.at=to;s.trip=null;if(to==='home'){const got=s.pack,away=s.away;s.pack=[];s.away=0;for(const i of got)if(i==='food')s.food++;else if(i==='scrap')s.scrap++;else if(PARTS[i])s.parts[i]=true;else s.home.push(i);let bike=false;if(!s.bike&&Object.keys(PARTS).every(k=>s.parts[k])){s.bike=true;bike=true}return{home:true,got,bike,away}}
const p=at(to);s.went++;if(p.hood==='orchard')s.edge=true;const first=!s.been[p.hood]&&p.zone>0;s.been[p.hood]=1;if(s.until[to]===undefined)inside(s,to).floor=1;return{here:true,first}}
const WORDS=['All quiet','They’re stirring','They’re coming'];
/** Opens one thing. An hour each. Something rare gets more likely each time there was nothing rare. */
function open(s,i){const id=s.at,p=at(id),I=inside(s,id),b=boxes(s,id)[i],B=BOX[b.k],f=I.floor;if(b.got)return null;pass(s,1);s.opened++;const arms=Math.max(.4,1-.2*ARMS.filter(x=>s.home.includes(x)||s.pack.includes(x)).length);
if(B.loud&&!quiet(s,b.k))I.stir=Math.min(2,I.stir+1);else if(roll(s)<.12*p.danger)I.stir=Math.min(2,I.stir+1);const risk=[.08,.38,.75][I.stir]*(.55+.3*p.danger);let hurt=0;if(roll(s)<risk*arms+.05*(f-1))hurt=1+Math.floor(roll(s)*(p.danger+(f>2?1:0)+(I.stir>1?1:0)));s.hp-=hurt;
const rare=.01+.058*p.danger+.05*(f-1)+(B.loud?.07:0)+.022*s.dry+.05*s.eye,got=[];let star=null;
const last=I.floors[0].every((x,j)=>x.got||x===b);if(s.hid[id]&&f===1&&(roll(s)<.45||last)){star=s.hid[id];delete s.hid[id]}
else if(roll(s)<rare){const own=B.r.filter(x=>!s.home.includes(x)&&!s.pack.includes(x)||x==='Case of cans'||x==='Medicine'),lost=s.bike||p.zone===0?[]:Object.keys(s.hid).filter(k=>PARTS[s.hid[k]]&&!s.tips.some(t=>t.what===s.hid[k]&&!t.done));if(lost.length&&roll(s)<.3){const k=pick(s,lost);star=s.hid[k];delete s.hid[k]}else if(own.length)star=pick(s,own)}
if(star){got.push(star);s.dry=0;s.rares++}else s.dry++;const n=(star?0:1)+(p.danger>1&&roll(s)<.55?1:0)+(f>1&&roll(s)<.4?1:0);for(let k=0;k<n;k++)got.push(pick(s,roll(s)<.3?B.u:B.c));
b.got=got;const eye=Math.min(3,Math.floor(s.opened/9)),grew=eye>s.eye;s.eye=eye;if(s.hp<=0)return{...fell(s),from:id};const room=Math.max(0,PACK-s.pack.length),left=got.slice(room);s.pack.push(...got.slice(0,room));if(left.some(x=>PARTS[x])){s.pack[0]=left.find(x=>PARTS[x])}
const told=[];for(const t of s.tips)if(!t.done){if(got.includes(t.what)&&t.place===id){t.done='right';told.push(t)}else if(t.place===id&&I.floors[0].every(x=>x.got)){t.done='wrong';told.push(t)}else if(got.includes(t.what)&&PARTS[t.what]){t.done='wrong';told.push(t)}}
if(empty(s,id)){s.until[id]=s.day+EMPTY}
return{got,star,hurt,left:left.length,told,grew,stir:I.stir}}
const climb=s=>{const I=inside(s,s.at);if(I.floor<at(s.at).floors){I.floor++;return true}return false};
const canStay=s=>s.at!=='home'&&s.at!=='light'&&!!s.in[s.at]&&s.in[s.at].floors[0].some(b=>b.got);
const fresh=s=>{for(const p of PLACES)if(s.until[p.id]&&s.until[p.id]<=s.day){delete s.until[p.id];delete s.in[p.id]}for(const k in s.in)s.in[k].stir=0;if(s.day>=2)s.lit=true};
/** A night away. Less rest, more company, and a whole day ahead of you where you already are. */
function stay(s){const I=inside(s,s.at),p=at(s.at),t={};s.day++;s.hour=0;s.away++;s.nights++;const j=s.pack.indexOf('food');if(j>=0){s.pack.splice(j,1);s.hp=Math.min(HP,s.hp+2);t.ate=true}else t.hungry=true;const r=.1+.06*p.danger+.1*I.stir;fresh(s);if(roll(s)<r)s.event={id:'visit',t:'You wake up. Something is at the door.',c:['Hold the door','Out the back'],line:['They may get in','Lose 2 hours']};else if(roll(s)<.28){const who=pick(s,['June','Ray']);s.event=meet(s,who,true)}return{...t,event:s.event}}
const meet=(s,who,out)=>({id:'friend',who,t:out?`Somebody knocks, softly. It’s ${who}, and ${who==='June'?'she':'he'} saw your light.`:`${who} is at the gate, and hungry.`,c:['Share a meal','Not today'],line:['1 food',''],no0:!(s.food>0||s.pack.includes('food'))});
function sleep(s){const t={};s.day++;s.hour=0;if(s.food>0){s.food--;s.hp=Math.min(HP,s.hp+4)}else{s.hp=Math.max(1,s.hp-1);t.hungry=true}fresh(s);if(s.day>=s.gate&&s.food>0){s.gate=s.day+2;s.event=meet(s,s.last==='June'?'Ray':s.last==='Ray'?'June':pick(s,['June','Ray']));s.last=s.event.who;t.event=s.event}return t}
function knock(s){pass(s,2);const arms=ARMS.filter(x=>s.home.includes(x)||s.pack.includes(x)).length;s.hp-=Math.max(1,9-2*arms+Math.floor(roll(s)*2));if(s.hp<=0)return fell(s);s.over='light';return{light:true}}
if(typeof module!=='undefined')module.exports={DAY,HP,PACK,PLACES,HOODS,PARTS,RARE,KIND,BOX,WORDS,quiet,XS,YS,HOME,at,start,go,answer,inside,boxes,open,climb,canStay,stay,sleep,knock,hours,road,length,facts,empty,tipsAt};
