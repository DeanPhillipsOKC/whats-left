// A bot that plays well. It is only for the simulator and for reading journals. The game itself gives no advice.
const G=require('./logic.js');const{look,active,on,caught,reach,touch,far,behind,LEVELS,KINDS}=G;
function pick(s){const A=active(s).filter(p=>p.ap>0),L=LEVELS[s.n];if(!A.length)return null;const R=new Map,rs=p=>{let r=R.get(p);if(!r)R.set(p,r=reach(s,p));return r},ok=(p,m,z)=>{const l=look(s,p,m,z,rs(p));return l.no===undefined?l:null},near=(p,to)=>{let b=null;const f=dist(s,to);for(const c of rs(p).values()){const v=f(c)+c.d*.010;if(c.d&&(!b||v<b.v))b={c,v}}return b&&b.c};
const walk=(p,c)=>c&&[p.id,'walk',{x:c.x,y:c.y}];
if(L.win==='fetch'){const goal=s.got?{x:L.exit[0],y:L.exit[1]}:s.item;for(const p of A){const c=near(p,goal);if(!c)continue;if(s.got){if(dist(s,goal)(p)>dist(s,goal)(c)+.1)return walk(p,c)}else if(!caught(s,p)&&p.id===(A.find(q=>!caught(s,q))||{}).id&&dist(s,goal)(p)>dist(s,goal)(c)+.3)return walk(p,c)}}
for(const p of A)for(const z of s.dead)if(z.down||z.held&&z.held!==p.id){const l=ok(p,'strike',z);if(l&&!(z.held===p.id))return[p.id,'strike',{z:z.id}]}
for(const p of A)for(const z of s.dead){const l=ok(p,'strike',z);if(l&&!l.walk&&l.p===100)return[p.id,'strike',{z:z.id}]}
for(const p of A){if(caught(s,p)||p.ap<2)continue;let b=null;for(const z of s.dead)if(!z.down&&z.after!==p.id)for(const c of rs(p).values())if(c.d&&far(c,z)<=1.200&&touch(s,c,z)&&behind(c,z)&&!s.dead.some(q=>q!==z&&q.after===p.id&&far(q,c)<1.500)&&(!b||c.d<b.d))b=c;if(b)return walk(p,b)}
for(const p of A){const z=on(s,p).find(z=>{const l=ok(p,'strike',z);return l&&l.dmg>=z.hp});if(z)return[p.id,'strike',{z:z.id}]}
for(const p of A){const l=ok(p,'use');if(l&&l.who.length>1)return[p.id,'use',{}]}
for(const p of A){const q=A.find(a=>a!==p);for(const z of on(s,p)){const l=ok(p,'shove',z);if(l&&l.to.fall&&(p.ap>1||q&&!caught(s,q)&&far(q,z)<3))return[p.id,'shove',{z:z.id}]}if(q&&!caught(s,q)&&p.can.includes('hold'))for(const z of on(s,p))if(far(q,z)<3&&ok(p,'hold',z))return[p.id,'hold',{z:z.id}]}
for(const p of A)if(on(s,p).length&&p.ap===1&&ok(p,'guard'))return[p.id,'guard',{}];
for(const p of A){const z=on(s,p)[0];if(z)return[p.id,'strike',{z:z.id}]}
for(const p of A)if(p.shots&&s.noise<2){const z=s.dead.find(z=>z.k==='fast'&&ok(p,'shoot',z));if(z)return[p.id,'shoot',{z:z.id}]}
for(const p of A)if(p.ap===1&&!p.guard&&ok(p,'guard'))return[p.id,'guard',{}];
for(const p of A){const z=s.dead.slice().sort((a,b)=>far(a,p)-far(b,p))[0];if(z&&far(z,p)>4&&L.win==='clear'){const c=near(p,z);if(c)return walk(p,c)}}
for(const p of A)if(!p.guard&&ok(p,'guard'))return[p.id,'guard',{}];return null}
/** How far it is on foot, around the furniture. Kept for each map. */
const maps={};function dist(s,to){const k=s.n+':'+to.x+','+to.y;let m=maps[k];if(!m){m=maps[k]=new Map;const q=[[Math.round(to.x),Math.round(to.y),0]];while(q.length){const[x,y,d]=q.shift(),i=x*100+y;if(m.has(i)||d&&'#TCS*'.includes(G.cell(s,x,y)))continue;m.set(i,d);for(const[a,b]of[[1,0],[-1,0],[0,1],[0,-1]])q.push([x+a,y+b,d+1])}}return c=>{const i=Math.round(c.x)*100+Math.round(c.y);return(m.has(i)?m.get(i):30)+Math.hypot(c.x-to.x,c.y-to.y)*.3}}
module.exports={pick};
