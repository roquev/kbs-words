'use strict';
/* Pont vers Android (window.KBSNative). Sans Android : données fictives pour l'aperçu. */
const N = window.KBSNative || null;
const keyOf = a => { a=String(a||'').trim(); if (/[a-z]/i.test(a)) return a.toLowerCase(); const d=a.replace(/\D/g,''); return d.slice(-9) || a; };
const listeners = {};
const on = (t,f) => { listeners[t]=f; };
const emit = (t,d) => { if (listeners[t]) listeners[t](d); };
window.KBSApp = { onEvent: emit, back: () => (typeof goBack==='function' ? goBack() : false) };

const api = N ? {
  native:true,
  state:()=>JSON.parse(N.getState()||'{}'), save:s=>N.saveState(JSON.stringify(s)),
  isDefault:()=>N.isDefault(), askDefault:()=>N.requestDefault(),
  convs:()=>N.loadConversations(), msgs:(t,a,l)=>N.loadMessages(String(t),a,l), search:q=>N.search(q),
  contacts:()=>N.loadContacts(), sims:()=>JSON.parse(N.getSims()||'[]'),
  send:(a,b,s)=>N.send(JSON.stringify(a),b,s), resend:(id,a,b,s)=>N.resend(String(id),a,b,s),
  read:(t,a)=>N.markRead(String(t),a), delThread:t=>N.deleteThread(String(t)), delMsg:id=>N.deleteMessage(String(id)),
  sched:()=>JSON.parse(N.getScheduled()||'[]'), schedule:o=>N.schedule(JSON.stringify(o)), unschedule:id=>N.unschedule(id),
  image:k=>N.getImage(k)||'', pick:k=>N.pickImage(k), clearImage:k=>N.clearImage(k),
  hasPin:()=>N.hasPin(), setPin:p=>N.setPin(p), checkPin:p=>N.checkPin(p),
  secure:b=>N.setSecure(b), bars:(h,l,n,nl)=>N.setBars(h,l,n,nl), viewing:k=>N.setViewing(k||''),
  copy:t=>N.copy(t), share:t=>N.share(t), dial:a=>N.dial(a), open:u=>N.openUrl(u), vib:()=>N.vibrate(),
  exportB:()=>N.exportBackup(), importB:()=>N.importBackup(), notif:()=>N.openNotificationSettings(), ready:()=>N.ready()
} : demoApi();

function demoApi() {
  const now=Date.now(), M=6e4, H=36e5, D=864e5; let id=100, pin=null, sch=[], img={};
  const T=[];
  const add=(a,n,u,l)=>T.push({t:T.length+1,a,n,u,m:l.map(([o,b,ago])=>({i:id++,o,b,d:now-ago,st:o?'delivered':'in',a}))});
  add('+2250700000001','Aya',2,[[0,'Bonsoir Sylvestre, tu es rentré ?',D+3*H],[1,'Oui, à l’instant. La route était longue.',D+2.9*H],[0,'Demain on se retrouve chez Tantie pour préparer le réveillon.',52*M],[0,'Tu apportes l’attiéké ?',4*M]]);
  add('+2250500000002','Serge Konan',0,[[1,'Le dossier est prêt pour lundi ?',5*H],[0,'Presque. Il me manque la page des signatures.',4.6*H],[1,'Je te la dépose ce soir.',4.5*H],[0,'Parfait, merci beaucoup.',4.4*H]]);
  add('KBS-CODE',null,1,[[0,'Votre code de connexion est 482 915. Il expire dans 10 minutes.',38*M]]);
  add('+2250100000003','Maman',0,[[0,'Mon fils, n’oublie pas de m’appeler dimanche.',D+6*H],[1,'Promis maman. Je t’embrasse.',D+5*H]]);
  add('+2252700000004',null,0,[[0,'Bonjour, votre colis est disponible au point relais. Horaires : 8 h à 18 h.',2*D]]);
  add('+2250700000005','Mariam Traoré',0,[[1,'Félicitations pour le bébé !',3*D],[0,'Merci ! Il pèse 3,4 kg et dort déjà bien.',3*D-H]]);
  add('PROMO-FLASH',null,0,[[0,'GAGNEZ un téléphone ! Répondez OUI au 0000.',4*D]]);
  add('+2250500000006','Coach Yao',0,[[0,'Entraînement avancé à 6 h 30 samedi.',6*D],[1,'Bien reçu coach.',6*D-H]]);
  const later=(t,d,ms=60)=>setTimeout(()=>emit(t,d),ms);
  const find=(t,a)=>T.find(x=>x.t==t)||T.find(x=>keyOf(x.a)===keyOf(a));
  const self={
    native:false, state:()=>({blocked:['promo-flash'],pinned:['700000001']}), save:()=>{}, isDefault:()=>true, askDefault:()=>{},
    convs:()=>later('convs',T.filter(x=>x.m.length).map(x=>{const l=x.m[x.m.length-1];return{t:x.t,k:keyOf(x.a),a:x.a,n:x.n,s:l.b,d:l.d,o:l.o,u:x.u,c:x.m.length};}).sort((a,b)=>b.d-a.d)),
    msgs:(t,a)=>{const x=find(t,a);later('msgs',{t:x?x.t:0,k:keyOf(a),more:false,list:x?x.m:[]},20);},
    search:q=>later('found',T.flatMap(x=>x.m.filter(m=>m.b.toLowerCase().includes(q.toLowerCase())).map(m=>({t:x.t,k:keyOf(x.a),a:x.a,n:x.n,s:m.b,d:m.d,o:m.o})))),
    contacts:()=>later('contacts',T.filter(x=>x.n).map(x=>({n:x.n,a:x.a})).sort((a,b)=>a.n.localeCompare(b.n))),
    sims:()=>[{id:1,n:'SIM 1'},{id:2,n:'SIM 2'}],
    send:(as,b)=>{as.forEach(a=>{let x=find(0,a);if(!x){x={t:T.length+1,a,n:null,u:0,m:[]};T.push(x);}const m={i:id++,o:1,b,d:Date.now(),st:'sending',a};x.m.push(m);setTimeout(()=>{m.st='sent';emit('changed',{});},700);setTimeout(()=>{m.st='delivered';emit('changed',{});},1700);});later('changed',{});},
    resend:()=>{}, read:(t,a)=>{const x=find(t,a);if(x&&x.u){x.u=0;later('changed',{});}},
    delThread:t=>{const i=T.findIndex(x=>x.t==t);if(i>=0)T.splice(i,1);later('changed',{});}, delMsg:i=>{T.forEach(x=>x.m=x.m.filter(m=>m.i!=i));later('changed',{});},
    sched:()=>sch, schedule:o=>{sch.push({...o,id:id++});later('sched',{});}, unschedule:i=>{sch=sch.filter(x=>x.id!==i);later('sched',{});},
    image:k=>img[k]||'', clearImage:k=>{delete img[k];later('image',{k});},
    pick:k=>{const f=document.createElement('input');f.type='file';f.accept='image/*';f.onchange=()=>{const r=new FileReader();r.onload=()=>{img[k]=r.result;emit('image',{k});};if(f.files[0])r.readAsDataURL(f.files[0]);};f.click();},
    hasPin:()=>!!pin, setPin:p=>{pin=p;}, checkPin:p=>p===pin?'ok':'no', secure:()=>{}, bars:()=>{}, viewing:()=>{},
    copy:t=>{try{navigator.clipboard.writeText(t).catch(()=>{});}catch(e){}}, vib:()=>{}, ready:()=>{}
  };
  for(const k of ['share','dial','open','exportB','importB','notif']) self[k]=()=>toast('Disponible dans l’application installée');
  return self;
}
