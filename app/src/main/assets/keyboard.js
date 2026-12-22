'use strict';
const LAYOUTS = {
  azerty:['AZERTY',['azertyuiop','qsdfghjklm','wxcvbn’']], qwerty:['QWERTY',['qwertyuiop','asdfghjkl','zxcvbnm']],
  qwertz:['QWERTZ',['qwertzuiop','asdfghjkl','yxcvbnm']], bepo:['BÉPO',['bépoèvdljz','auietsrnmc','àyxkqghf']], abc:['Alphabétique',['abcdefghij','klmnopqrst','uvwxyz’']]
};
const ACC = {a:'àâäæ',e:'éèêë',i:'îï',o:'ôöœ',u:'ùûü',c:'ç',n:'ñ',y:'ÿ','.':'…!?:;','’':'"«»-'};
const SYM = [['@#€%&*-+()','«»"’:;!?/=','_<>[]{}~'],['°^|\\$£¥§¶•','±×÷√π∞≠≤≥','©®™¿¡‰']];
const EMO = '😀😂🤣😊😍😘🥰😎🤩🤔😅😇🙂😉😋😜🤗🤭😏😌😴😢😭😡🥺😱🤯🥳😷🙄🤦🤷👍👎👏🙌🙏💪👌🤝👋🤞✌👀❤🧡💛💚💙💜🖤💔💯🔥✨🎉🎂🎁🎄🌹🌺🌴☀🌧⭐🌙🏠🚗🚕🏍✈📱💻📷📞📍⏰📅💰💵🛒📦🍚🍗🐟🍌🥭🍍🍹🍺☕⚽🏆🎵🎶✅❌⚠❓❗'.match(/\p{Extended_Pictographic}/gu);
const WORDS = 'je tu il elle nous vous ils bonjour bonsoir merci beaucoup demain aujourd’hui hier matin soir maison travail message téléphone appeler rappelle rappeler arrive arriver bien bientôt bonne journée soirée nuit comment avec pour dans mais aussi toujours jamais peut-être parce quand quoi pourquoi combien d’accord désolé rendez-vous famille maman papa frère sœur amour bisous argent envoyer envoie dimanche lundi mardi mercredi jeudi vendredi samedi semaine minutes heure attends attendre besoin problème question réponse possible important vraiment encore maintenant tout suite félicitations joyeux anniversaire noël année santé courage église école bureau route voiture'.split(' ');

const kb = { el:null, ta:null, shift:0, page:'abc', learned:[] };
kb.show = ta => { kb.ta=ta; kb.el=document.getElementById('kb'); kb.page='abc'; kb.shift=ta.value?0:1; kb.el.hidden=false; kb.draw(); };
kb.hide = () => { const e=document.getElementById('kb'); e.hidden=true; kb.ta=null; };
kb.open = () => !document.getElementById('kb').hidden;

kb.draw = () => {
  const c=S.kb, up=s=>kb.shift?s.toLocaleUpperCase('fr'):s;
  const key=(k,cls='',lab)=>`<button class="k ${cls}" data-k="${esc(k)}" ${lab?`aria-label="${lab}"`:''}>${k.length===1?esc(k):keyFace[k]||esc(k)}</button>`;
  const row=(ks,pre='',post='',cls='')=>`<div class="kr ${cls}">${pre}${[...ks].map(k=>key(up(k))).join('')}${post}</div>`;
  let h;
  if (kb.page==='emo') h=`<div class="emo">${EMO.map(e=>`<button data-k="${e}">${e}</button>`).join('')}</div>`;
  else {
    const rows = kb.page==='abc' ? LAYOUTS[c.layout][1] : SYM[kb.page==='sym'?0:1];
    h=(c.num||kb.page!=='abc'?row('1234567890','','','num'):'')+row(rows[0])+row(rows[1])+
      row(rows[2], kb.page==='abc'?key('shift',kb.shift?'w go':'w','Majuscules'):key(kb.page==='sym'?'sym2':'sym','w'), key('del','w','Effacer'));
  }
  h+=`<div class="kr">${key(kb.page==='abc'?'sym':'abc','w')}${kb.page==='emo'?'':key('emo','','Émojis')}${kb.page==='emo'?'':key(',')}${key(' ','sp','Espace').replace('> <',`>${kb.page==='abc'?LAYOUTS[c.layout][0]:'espace'}<`)}${kb.page==='emo'?key('del','w','Effacer'):key('.')}${key('enter','w go','Aller à la ligne')}</div>`;
  kb.el.className='kb-'+c.style;
  kb.el.innerHTML=`<div class="sug"></div>${h}`; kb.suggest();
};
const ks=(p)=>`<svg class="i"><path d="${p}"/></svg>`;
const keyFace={shift:ks('M12 4 4 12h4v7h8v-7h4z'),del:ks('M9 5h12v14H9l-6-7zM12 9l6 6M18 9l-6 6'),enter:ks('M20 5v8H5M9 9l-4 4 4 4'),sym:'?123',sym2:'=&lt;¶',abc:'ABC',emo:'<span style="font-size:20px">☺</span>'};

kb.word = () => { const t=kb.ta; return (t.value.slice(0,t.selectionStart).match(/[\p{L}’'-]+$/u)||[''])[0]; };
kb.suggest = () => {
  const box=kb.el.querySelector('.sug'); if(!box) return;
  const w=kb.word(), strip=s=>s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'');
  let l = w ? [...new Set([...kb.learned,...WORDS])].filter(x=>strip(x).startsWith(strip(w)) && x!==w).slice(0,3)
            : (kb.ta.value ? ['merci','bien','demain'] : ['Bonjour','Bonsoir','Merci']);
  if (w && w[0]!==w[0].toLowerCase()) l=l.map(x=>x[0].toUpperCase()+x.slice(1));
  box.innerHTML=l.map(x=>`<button data-s="${esc(x)}">${esc(x)}</button>`).join('');
};
kb.learn = msgs => { const n={}; msgs.filter(m=>m.o).forEach(m=>(m.b.match(/\p{L}[\p{L}’'-]{3,}/gu)||[]).forEach(w=>{w=w.toLowerCase();n[w]=(n[w]||0)+1;})); kb.learned=Object.keys(n).sort((a,b)=>n[b]-n[a]).slice(0,300); };
kb.insert = (s,back=0) => { const t=kb.ta,a=Math.max(0,t.selectionStart-back),e=t.selectionEnd; t.value=t.value.slice(0,a)+s+t.value.slice(e); t.selectionStart=t.selectionEnd=a+s.length; t.dispatchEvent(new Event('input',{bubbles:true})); };
kb.press = k => {
  if (!kb.ta) return; const t=kb.ta;
  if (S.kb.vib) api.vib();
  if (k==='shift') { kb.shift=kb.shift?0:1; return kb.draw(); }
  if (['sym','sym2','abc','emo'].includes(k)) { kb.page=k; return kb.draw(); }
  if (k==='del') { if (t.selectionStart!==t.selectionEnd) kb.insert(''); else if (t.selectionStart) kb.insert('', [...t.value.slice(0,t.selectionStart)].pop().length); }
  else kb.insert(k==='enter'?'\n':k);
  const before=t.value.slice(0,t.selectionStart), cap=(!before||/[.!?]\s$|\n$/.test(before))?1:0;
  if (kb.page==='abc' && kb.shift!==cap) { kb.shift=cap; kb.draw(); } else kb.suggest();
};
(() => {
  const root=document.getElementById('kb'); let rep=0, lp=0, held=null;
  const stop=()=>{clearInterval(rep);clearTimeout(rep);clearTimeout(lp);};
  root.addEventListener('mousedown',e=>e.preventDefault());
  root.addEventListener('pointerdown',e=>{
    const b=e.target.closest('button'); if(!b) return;
    if (b.closest('.emo')) return; // clic, pour laisser défiler
    if (b.dataset.s!=null) { kb.insert(b.dataset.s+' ',kb.word().length); kb.shift=0; kb.draw(); return; }
    if (b.closest('.acc')) return;
    root.querySelector('.acc')?.remove(); stop(); held=null;
    const k=b.dataset.k;
    if (k==='del') { kb.press(k); rep=setTimeout(()=>{rep=setInterval(()=>kb.press('del'),60);},380); return; }
    const ac=ACC[k.toLowerCase()];
    if (!ac) return kb.press(k);
    held=k; b.classList.add('dn');
    lp=setTimeout(()=>{ held=null; b.classList.remove('dn');
      const d=document.createElement('div'); d.className='acc'; const up=k!==k.toLowerCase();
      d.innerHTML=[...ac].map(x=>{x=up?x.toLocaleUpperCase('fr'):x;return `<button data-k="${esc(x)}">${esc(x)}</button>`;}).join('');
      const r=b.getBoundingClientRect(),p=document.getElementById('app').getBoundingClientRect(),w=ac.length*42+8;
      d.style.left=Math.max(4,Math.min(p.width-w-4,r.left-p.left-w/2+r.width/2))+'px'; d.style.bottom=(p.bottom-r.top+4)+'px'; root.appendChild(d); },360);
  });
  const up=()=>{ stop(); if (held) { const k=held; held=null; root.querySelectorAll('.dn').forEach(x=>x.classList.remove('dn')); kb.press(k); } };
  addEventListener('pointerup',up); addEventListener('pointercancel',()=>{stop();held=null;});
  root.addEventListener('click',e=>{ const b=e.target.closest('.emo button,.acc button'); if(b){ const pop=b.closest('.acc'); kb.press(b.dataset.k); pop?.remove(); }
    else if (e.detail===0) { const x=e.target.closest('button'); if(x) x.dataset.s!=null?kb.insert(x.dataset.s+' ',kb.word().length):kb.press(x.dataset.k); } });
  root.addEventListener('contextmenu',e=>e.preventDefault());
})();
