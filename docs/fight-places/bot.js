// A bot that plays well. It is only for the simulator and for reading logs. The game itself gives no advice.
const{look,active,on,caught,goCost,place,LEVELS,KINDS}=require('./logic.js');
/** What a good player would do next, and why. It follows the same few ideas that the game wants to teach. */
function hint(s){const A=active(s).filter(p=>p.ap>0),nm=(p,a,b)=>p.id==='you'?a:b,say=(p,m,z,t)=>({id:p.id,m,z:z?z.id:null,t}),its=q=>q==='you'?'you':'Mara',can=(p,m,z)=>!look(s,p,m,z).no,L=LEVELS[s.n];
if(L.win==='fetch'){const all=active(s);for(const p of A)if(place(s,p).use==='take'&&can(p,'use',null))return say(p,'use',null,`${nm(p,'You are','Mara is')} next to the medicine, and nothing is in the way. Take it.`);
if(s.got){for(const p of A)if(p.at!=='door'&&p.ap>=goCost(s,p))return{...say(p,'go',null,caught(s,p)?`Break away and run. ${nm(p,'You don’t','She doesn’t')} have to win this.`:'You have it. Back to the doorway.'),at:'door'};if(all.every(p=>p.at==='door'))for(const p of A)if(can(p,'use',null))return say(p,'use',null,'You have it. Get out, both of you.')}
else if(!all.some(p=>p.at==='back')){const p=A.find(p=>!caught(s,p));if(p)return{...say(p,'go',null,`Nothing is on ${its(p.id)} yet. ${nm(p,'Run','She can run')} for the back.`),at:'back'}}}
for(const p of A){const z=s.dead.find(z=>z.down&&!z.away&&can(p,'strike',z)&&look(s,p,'strike',z).p===100);if(z)return say(p,'strike',z,'One is on the floor. Finish it before it gets up. That never misses.')}
for(const p of A){const z=s.dead.find(z=>z.held&&z.held!==p.id&&can(p,'strike',z));if(z)return say(p,'strike',z,`${nm(p,'Mara holds one. Strike it now.','You hold one. Mara can strike it now.')} That never misses.`)}
for(const p of A){const w=place(s,p),n=on(s,p);if(n.length>1&&can(p,'use',null)&&['coffee','topple'].includes(w.use))return say(p,'use',null,`${n.length} are on ${its(p.id)}. ${w.use==='coffee'?'The coffee gets all of them.':'The shelf gets all of them.'}`)}
for(const p of A){const z=s.dead.find(z=>z.after&&z.after!==p.id&&!z.away&&!z.down&&!z.held&&can(p,'strike',z));if(z)return say(p,'strike',z,`Nothing is on ${its(p.id)}, so ${nm(p,'you','she')} can get behind the one on ${its(z.after)}. That never misses.`)}
for(const p of A){const z=on(s,p).find(z=>look(s,p,'strike',z).dmg>=z.hp);if(z)return say(p,'strike',z,'One more hit, and that one is done.')}
for(const p of A){const n=on(s,p),z=n[0],q=A.find(a=>a!==p);if(z&&place(s,p).wall&&!s.used[place(s,p).wall]&&can(p,'shove',z)&&(p.ap>1||q&&!caught(s,q)))return say(p,'shove',z,`${nm(p,'You stand','Mara stands')} at the ${place(s,p).wall}. Shove it in, and it falls.`);if(z&&q&&!caught(s,q)&&can(p,'hold',z))return say(p,'hold',z,'Hold it, and Mara can kill it with one blow.')}
for(const p of A){const n=on(s,p);if(n.length&&p.ap===1&&can(p,'guard'))return say(p,'guard',null,`One action left, and ${n.length>1?n.length+' are':'one is'} on ${its(p.id)}. Guard throws it off, and then it’s on the floor.`)}
for(const p of A){const z=s.dead.find(z=>!z.after&&can(p,'strike',z));if(z)return say(p,'strike',z,'That one hasn’t noticed anybody. Get behind it.')}
for(const p of A){const n=on(s,p);if(n.length)return say(p,'strike',n[0],`${n.length>1?'Two against one is bad. Thin them out.':'Hit it while it’s the only one.'}`)}
for(const p of A)if(L.win==='clear'&&p.at==='middle')return{...say(p,'go',null,`${nm(p,'You stand','Mara stands')} in the open. The table is a better place to fight.`),at:'table'};
for(const p of A)if(!p.guard&&s.dead.some(z=>z.after===p.id&&z.away<=KINDS[z.k].go))return say(p,'guard',null,`One reaches ${its(p.id)} next turn. Being ready costs nothing now.`);return null}
module.exports={hint};
