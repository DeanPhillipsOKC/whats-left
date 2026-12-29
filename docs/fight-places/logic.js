// A fight without squares. Everybody is at a place in the room, and each of the dead is so many turns away from whoever it is after. A plain swing can miss. Whatever is set up well never does.
const NOISE=4,ODDS={strike:75,shove:85,shoot:85};
const roll=(s,p)=>{s.r=(s.r+0x6D2B79F5)|0;let t=Math.imul(s.r^s.r>>>15,1|s.r);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296*100<p};
const KINDS={slow:{n:'Shambler',hp:3,go:1,bite:1},fast:{n:'Runner',hp:2,go:2,bite:1},big:{n:'Big one',hp:6,go:1,bite:2}};
const WHO={you:{name:'You',hp:4,hit:1,arm:'knife',can:['strike','shove','hold','guard','shout']},mara:{name:'Mara',hp:4,hit:2,arm:'bat',loud:1,can:['strike','shove','shoot','guard','shout'],shots:2}};
/** What a place is good for. wall: a shove ends on the floor. far: they need a turn longer to get there. one: only one can reach you. use: a thing to do there. */
const LEVELS=[
{name:'The diner',goal:'Stop all of them.',win:'clear',map:['#######','#..C..D','#.....#','#.....#','#.T...#','#.....#','#.....#','#.....#','###D###'],
 at:{middle:{n:'Middle',x:4.200,y:4.800,t:'Nothing here helps you.'},table:{n:'Table',x:2.900,y:4,wall:'table',t:'Shove one into it, and it falls.'},counter:{n:'Counter',x:3,y:1.750,far:1,use:'coffee',t:'A shove sends one back over it, 2 turns away.'},door:{n:'Doorway',x:3,y:7.300,one:1,t:'Only one can reach you. New ones come in here.'}},
 start:{you:'middle',mara:'middle'},dead:[['slow',1,'you'],['slow',1,'mara'],['slow',2,null],['fast',3,'mara'],['slow',2,'you'],['slow',2,'mara'],['slow',3,null]],from:[[2.700,6],[5.300,5.900],[1.300,2.700],[5.300,1.300],[1.500,5.400],[4.600,2.600],[2.900,2.900]],come:[5],gate:[5.600,1]},
{name:'The pharmacy',goal:'Get the medicine from the back, then get both of you out.',win:'fetch',map:['#######','#*....#','#.....#','#.....D','#..S..#','#.....#','#.....#','#..C..#','#D#####'],
 at:{door:{n:'Doorway',x:1.200,y:7.300,one:1,use:'leave',t:'Only one can reach you. New ones come in here.'},shelf:{n:'Shelf',x:2.100,y:4.200,wall:'shelf',use:'topple',t:'Shove one into it, or pull it down on them.'},counter:{n:'Counter',x:4.200,y:7.200,far:1,t:'A shove sends one back over it, 2 turns away.'},back:{n:'Back',x:1.900,y:1.500,use:'take',t:'The medicine is here.'}},
 start:{you:'door',mara:'door'},dead:[['slow',1,'mara'],['slow',2,'you'],['fast',3,null],['slow',3,null],['big',3,'mara'],['slow',3,'you']],from:[[2.600,6.200],[1.300,5.300],[5.200,1.700],[3.600,2],[4.800,4.600],[2.900,3.100]],come:[4,6,8],gate:[5.600,3]}];
const USES={coffee:{n:'Hot coffee',once:1},topple:{n:'Pull it down',once:1},take:{n:'Take medicine'},leave:{n:'Go out'}};
const up=p=>p.hp>0&&!p.gone,active=s=>s.people.filter(up),place=(s,p)=>LEVELS[s.n].at[p.at],on=(s,p)=>s.dead.filter(z=>z.after===p.id&&!z.away&&!z.down&&!z.held),caught=(s,p)=>on(s,p).length>0;
function start(n,seed=1){const L=LEVELS[n];return{r:seed|0,n,turn:1,noise:0,due:0,got:0,ids:L.dead.length,used:{},over:null,people:Object.keys(L.start).map(id=>({id,at:L.start[id],...WHO[id],max:WHO[id].hp,ap:2,guard:0,hold:null})),dead:L.dead.map(([k,away,after],id)=>({id,k,hp:KINDS[k].hp,away,after,down:0,held:null}))}}
/** What a move does to this one, in the words on the button. no: why it can't. ap: what it costs. */
function look(s,p,m,z){const L=LEVELS[s.n],w=place(s,p),mine=z&&z.after===p.id,K=z&&KINDS[z.k];if(p.ap<1)return{no:'Nothing left'};
if(m==='guard')return p.guard?{no:'Ready'}:{t:'Throws the next one off'};if(m==='shout')return s.dead.some(q=>q.after!==p.id&&q.away>0&&!q.down&&!q.held)?{t:`They come for ${p.id==='you'?'you':'her'}`,loud:1}:{no:'Nobody to call'};
if(m==='use'){const u=w.use;if(!u)return{no:w.t,plain:1};if(s.used[u])return{no:'Gone'};if(u==='take')return s.got?{no:'You have it'}:caught(s,p)?{no:'One is on you'}:p.ap<2?{no:'Takes both actions'}:{t:'Takes both actions',ap:2};if(u==='leave')return s.got?{t:'You’re safe'}:{no:'Not without the medicine'};const near=on(s,p);if(!near.length)return{no:'When one is on you'};return u==='coffee'?{t:near.length>1?'All on you fall':'It falls'}:{t:near.length>1?`Kills all ${near.length} on you`:'Kills it',loud:2}}
if(!z)return{no:'Pick one'};const kill=z.down?'on the floor':z.held&&z.held!==p.id?'held':'';
if(m==='shoot')return p.shots<1?{no:'Empty'}:{t:z.hp>4?`Health ${z.hp} to ${z.hp-4}`:`Kills it, ${p.shots} left`,dmg:4,loud:3,p:z.down||z.held&&z.held!==p.id?100:ODDS.shoot};
if(m==='strike'){if(kill&&(!z.away||z.held))return caught(s,p)&&!mine?{no:'One is on you'}:hit(z,z.k==='big'?4:9,p,1,kill);if(mine)return z.away?{no:'Not here yet'}:hit(z,p.hit,p,1);if(z.away&&z.after)return{no:'Not here yet'};if(caught(s,p))return{no:'One is on you'};if(p.ap<2)return{no:'Takes both actions'};return hit(z,z.k==='big'?4:9,p,2,z.after?'from behind':'from behind')}
if(!mine)return{no:z.after?`It’s after ${z.after==='you'?'you':'Mara'}`:'Too far'};if(z.away)return{no:'Not here yet'};if(z.down)return{no:'On the floor'};
if(m==='hold')return p.hold===z.id?{no:'You have it'}:{t:'It can’t bite'};if(m==='shove')return z.k==='big'?{no:'Too heavy'}:w.wall&&!s.used[w.wall]?{t:`Into the ${w.wall}. It falls`,fall:1,p:ODDS.shove}:{t:w.far?'Over the counter, 2 turns':'Back, a turn away',back:w.far?2:1,p:ODDS.shove}}
const hit=(z,d,p,ap,why)=>({t:d>=z.hp?`Kills it${why?', '+why:''}`:`Health ${z.hp} to ${z.hp-d}`,dmg:d,loud:p.loud||0,ap,p:why?100:ODDS.strike});
const free=(s,z)=>s.people.forEach(p=>{if(p.hold===z.id)p.hold=null}),letGo=(s,p)=>{if(p.hold!=null){const z=s.dead.find(q=>q.id===p.hold);if(z)z.held=null;p.hold=null}};
function wound(s,z,d,out){z.hp-=d;out.push({t:'hit',id:z.id,d,dies:z.hp<=0});if(z.hp<=0){free(s,z);s.dead=s.dead.filter(q=>q!==z)}}
function loud(s,n,out){if(!n)return;s.dead.forEach(z=>{if(!z.after)z.after=closest(s,z)});s.noise+=n;if(s.noise>=NOISE){s.noise-=NOISE;s.due++;out.push({t:'heard'})}}
const closest=s=>{const L=active(s);return L.length?L.slice().sort((a,b)=>s.dead.filter(z=>z.after===a.id).length-s.dead.filter(z=>z.after===b.id).length)[0].id:null};
const goCost=(s,p)=>caught(s,p)?2:1;
function act(s,id,m,o={}){const p=s.people.find(q=>q.id===id),L=LEVELS[s.n],out=[];if(!p||!up(p)||p.ap<1||s.over)return out;
if(m==='go'){const c=goCost(s,p),w=L.at[o.at];if(!w||p.at===o.at||p.ap<c)return out;letGo(s,p);p.guard=0;p.ap-=c;p.at=o.at;for(const z of s.dead)if(z.after===p.id&&!z.held){if(!z.away)z.away=1;}out.push({t:'go',id})}
else{const z=o.z!=null?s.dead.find(q=>q.id===o.z):null,l=look(s,p,m,z);if(l.no)return out;if(m!=='hold')letGo(s,p);p.guard=0;p.ap-=l.ap||1;const w=place(s,p);out.push({t:m,id,z:z?z.id:null,use:m==='use'?w.use:null,behind:l.ap===2&&m==='strike'});
if(m==='guard')p.guard=1;if(m==='shoot')p.shots--;const ok=!l.p||l.p>=100||roll(s,l.p);if(!ok)out.push({t:'miss',id,z:z.id});if(l.dmg&&ok)wound(s,z,l.dmg,out);
if(m==='shove'&&ok){free(s,z);z.held=null;if(l.fall){z.down=1;out.push({t:'fall',id:z.id})}else{z.away=l.back;out.push({t:'back',id:z.id})}}
if(m==='hold'){p.hold=z.id;z.held=p.id}if(m==='shout')s.dead.forEach(q=>{if(q.away>0&&!q.down&&!q.held)q.after=p.id});
if(m==='use'){const u=w.use;if(USES[u].once)s.used[u]=1;if(u==='take'){s.got=1;out.push({t:'got',id})}if(u==='leave'){p.gone=1;p.ap=0;out.push({t:'left',id});s.dead.forEach(q=>{if(q.after===p.id){q.after=closest(s);q.away=Math.max(1,q.away)}})}if(u==='coffee')on(s,p).forEach(q=>{q.down=1;out.push({t:'fall',id:q.id})});if(u==='topple'){s.used.shelf=1;on(s,p).forEach(q=>wound(s,q,9,out))}}
loud(s,l.loud||0,out)}done(s,out);return out}
/** The dead take their turn. */
function pass(s){const out=[],L=LEVELS[s.n];if(s.over)return out;for(const z of s.dead.slice()){const p=s.people.find(q=>q.id===z.after);if(z.down){z.down--;if(!z.down)out.push({t:'rise',id:z.id});continue}if(z.held){out.push({t:'struggle',id:z.id});continue}if(!p||!up(p))continue;
if(!z.away){out.push({t:'lunge',id:z.id,p:p.id});if(p.guard){p.guard=0;if(z.k==='big')out.push({t:'block',id:p.id});else{z.down=2;out.push({t:'throw',id:p.id},{t:'fall',id:z.id})}}else{p.hp-=KINDS[z.k].bite;out.push({t:'bite',id:p.id,d:KINDS[z.k].bite,down:p.hp<=0});if(p.hp<=0){letGo(s,p);s.dead.forEach(q=>{if(q.after===p.id){q.after=closest(s);q.away=Math.max(1,q.away)}})}}continue}
const full=place(s,p).one&&s.dead.some(q=>q!==z&&q.after===p.id&&!q.away);z.away=Math.max(full?1:0,z.away-KINDS[z.k].go)}out.push({t:'move'});
s.dead.forEach(z=>{if(z.down===2)z.down=1;z.held=null});s.people.forEach(p=>{p.hold=null;p.guard=0;p.ap=up(p)?2:0});s.turn++;
const want=s.due+((L.come||[]).includes(s.turn)?1:0);s.due=0;for(let i=0;i<want;i++){const near=active(s).find(p=>place(s,p).one),z={id:s.ids++,k:'slow',hp:3,away:near?1:3,after:near?near.id:closest(s),down:0,held:null};s.dead.push(z);out.push({t:'come',id:z.id})}
if(s.turn===3)s.dead.forEach(z=>{if(!z.after)z.after=closest(s)});done(s,out);return out}
const coming=s=>s.due+((LEVELS[s.n].come||[]).includes(s.turn+1)?1:0);
function done(s,out){if(s.over)return;const gone=s.people.some(p=>p.gone);if(!active(s).length)s.over=gone?'won':'lost';else if(LEVELS[s.n].win==='clear'&&!s.dead.length&&!s.due)s.over='won';if(s.over)out.push({t:'over',how:s.over})}
const copy=s=>JSON.parse(JSON.stringify(s)),ahead=s=>{const c=copy(s);pass(c);return{hurt:s.people.map(p=>Math.max(0,p.hp-c.people.find(q=>q.id===p.id).hp))}};
if(typeof module!=='undefined')module.exports={LEVELS,KINDS,WHO,NOISE,USES,start,act,pass,look,active,copy,ahead,up,on,caught,coming,goCost,place};
