'use strict';
const $=(s,r=document)=>r.querySelector(s), view=$('#view');
function esc(s){return String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));}
const P={msg:'M4 5h16v11H10l-5 4v-4H4z',clock:'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M12 7v5l3 2',lock:'M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3',brush:'M20 3c-6 3-9 7-11 11l3 3c4-2 7-6 8-14M8 15c-3 0-3 4-6 5 4 2 9 1 9-2z',gear:'M4 7h10M18 7h2M4 17h2M10 17h10M16 5v4M8 15v4',search:'M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13M15.5 15.5 21 21',back:'M15 5l-7 7 7 7',more:'M12 5v.1M12 12v.1M12 19v.1',plus:'M12 5v14M5 12h14',send:'M4 12 20 4l-5 16-3-7zM12 13l8-9',pin:'M9 3h6l-1 7 3 3H7l3-3zM12 13v8',phone:'M5 4h4l2 5-2 2c1 2 2 3 4 4l2-2 5 2v4c-9 1-16-6-15-15',kb:'M3 6h18v12H3zM7 10h.1M11 10h.1M15 10h.1M8 14h8',x:'M6 6l12 12M18 6 6 18',star:'M12 4l2.4 5 5.6.7-4 3.9 1 5.4-5-2.7-5 2.7 1-5.4-4-3.9 5.6-.7z',check:'M5 13l4 4L19 7',dbl:'M2 13l4 4L16 7M11 16l1 1L22 7',warn:'M12 4 3 20h18zM12 10v4M12 17v.1',box:'M4 8h16v12H4zM3 4h18v4H3zM10 12h4',ban:'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M6 6l12 12',del:'M9 5h12v14H9l-6-7zM12 9l6 6M18 9l-6 6',right:'M9 5l7 7-7 7',menu:'M4 7h16M4 12h16M4 17h16'};
const ic=(n,c='')=>`<svg class="i ${c}" viewBox="0 0 24 24" aria-hidden="true"><path d="${P[n]}"/></svg>`;

const S=Object.assign({theme:'velours',night:false,nightTheme:'minuit',bubble:'ronde',wall:'points',font:0,size:16,accent:'',owner:'KOFFI BROU SYLVESTRE',sig:'',undo:5,sim:0,plain:false,hideNotif:false,
  quick:['J’arrive dans 10 minutes.','Je te rappelle.','D’accord, merci.','Je suis en réunion.','Où es-tu ?'],pinned:[],archived:[],priv:[],blocked:[],words:[],stars:[],drafts:{},per:{},names:{}},api.state());
S.kb=Object.assign({on:true,layout:'azerty',style:'doux',num:true,vib:true},S.kb);
const save=()=>api.save(S);
let convs=null, contacts=[], sched=api.sched(), stack=[{s:'home'}], filter='tous', msgs=[], limit=200, more=false, pending=null, unlocked=false, isDef=api.isDefault(), q='', found=[];
const cur=()=>stack[stack.length-1];
if(!api.native) $('#demo').hidden=false;

/* ---------- thème ---------- */
function curTheme(k){const h=new Date().getHours(); if(k&&S.per[k])return S.per[k]; return S.night&&(h>=19||h<6)?S.nightTheme:S.theme;}
function paint(){
  const r=cur(), t=themeById(curTheme(r.s==='chat'?r.k:null)), v=themeVars(t,r.s==='chat'&&S.per[r.k]?'':S.accent), root=document.documentElement;
  applyVars(root,v); root.style.setProperty('--font',FONTS[S.font][1]); root.style.setProperty('--msg',S.size+'px');
  document.body.classList.toggle('isdark',!!t.dark);
  const light=h=>{const [a,b,c]=hex(h);return a*.3+b*.59+c*.11>150;};
  api.bars(v.head,light(v.head),v.surface,light(v.surface));
}
/* ---------- outils ---------- */
let tt; function toast(m){const e=$('#toast');e.textContent=m;e.hidden=false;clearTimeout(tt);tt=setTimeout(()=>e.hidden=true,2600);}
const nameOf=c=>c.n||S.names[c.k]||c.a;
const has=(l,k)=>S[l].includes(k), tog=(l,k,v)=>{S[l]=S[l].filter(x=>x!==k);if(v)S[l].push(k);save();};
const hm=d=>new Date(d).toLocaleTimeString('fr',{hour:'2-digit',minute:'2-digit'});
const dayN=d=>{const a=new Date(d),b=new Date();a.setHours(0,0,0,0);b.setHours(0,0,0,0);return Math.round((b-a)/864e5);};
const when=d=>{const n=dayN(d);return n<=0?hm(d):n===1?'Hier':n<7?new Date(d).toLocaleDateString('fr',{weekday:'short'}):new Date(d).toLocaleDateString('fr',{day:'numeric',month:'short'});};
const dayT=d=>{const n=dayN(d);return n===0?'Aujourd’hui':n===1?'Hier':new Date(d).toLocaleDateString('fr',{weekday:'long',day:'numeric',month:'long',year:n>300?'numeric':undefined});};
const AV=['#8a2350','#a0521a','#1f6b3a','#0a6a78','#3a479f','#7b2d8e','#8c6a10','#a33232'];
function av(c,cls=''){const n=nameOf(c);let h=0;for(const x of c.k)h=(h*31+x.charCodeAt(0))>>>0;const ini=/\p{L}/u.test(n)?n.split(/[\s-]+/).map(w=>w[0]).filter(Boolean).slice(0,2).join('').toUpperCase():'#';return `<span class="av ${cls}" style="background:${AV[h%8]}">${esc(ini)}</span>`;}
const logo=(c='')=>{const l=api.image('logo');return `<img class="logo ${l?'':c}" alt="Logo KBS" src="${l||'logo.png'}">`;};
const plateIf=()=>{const h=hex(themeVars(themeById(curTheme()),'').head);return h[0]*.3+h[1]*.59+h[2]*.11>95?'plate':'';};
const isSpam=c=>has('blocked',c.k)||(!c.n&&S.words.some(w=>w&&(c.s||'').toLowerCase().includes(w.toLowerCase())));
const GSM=/^[@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !"#¤%&'()*+,\-./0-9:;<=>?¡A-ZÄÖÑÜ§¿a-zäöñüà^{}\\[~\]|€]*$/;
const plain=s=>s.replace(/[’‘]/g,"'").replace(/[«»“”]/g,'"').replace(/…/g,'...').replace(/œ/g,'oe').replace(/Œ/g,'OE').replace(/[–—]/g,'-').replace(/\u00a0/g,' ').replace(/[^\x00-\x7f]/g,c=>GSM.test(c)?c:c.normalize('NFD').replace(/[\u0300-\u036f]/g,''));
function parts(s){if(GSM.test(s)){let n=0;for(const c of s)n+='^{}\\[~]|€'.includes(c)?2:1;const p=n<=160?1:Math.ceil(n/153);return[p,(n<=160?160:p*153)-n];}const n=s.length,p=n<=70?1:Math.ceil(n/67);return[p,(n<=70?70:p*67)-n];}
const finalText=s=>{let x=s.trim()+(S.sig?'\n'+S.sig:'');return S.plain?plain(x):x;};

/* ---------- feuilles ---------- */
let sheetCb=null;
function sheet(title,items,sub){const e=$('#sheet');sheetCb=items;e.innerHTML=`<div class="in" role="dialog" aria-label="${esc(title)}"><h2>${esc(title)}</h2>${sub?`<p>${esc(sub)}</p>`:''}${items.map((i,n)=>`<button class="set ${i[2]||''}" data-sh="${n}"><span class="grow">${esc(i[0])}</span></button>`).join('')}</div>`;e.hidden=false;}
function ask(title,sub,fields,ok,cb){const e=$('#sheet');sheetCb=cb;e.innerHTML=`<form class="in" role="dialog" aria-label="${esc(title)}"><h2>${esc(title)}</h2>${sub?`<p>${esc(sub)}</p>`:''}${fields.map((f,i)=>`<label class="field"><span>${esc(f.l)}</span>${f.t==='area'?`<textarea id="f${i}" rows="3">${esc(f.v)}</textarea>`:f.t==='select'?`<select id="f${i}">${f.o.map(o=>`<option value="${esc(o[0])}">${esc(o[1])}</option>`).join('')}</select>`:`<input id="f${i}" type="${f.t||'text'}" value="${esc(f.v||'')}" ${f.min?`min="${f.min}"`:''}>`}</label>`).join('')}<div class="btns"><button type="button" class="btn" data-close>Annuler</button><button class="btn p">${esc(ok)}</button></div></form>`;
  e.hidden=false;$('form',e).onsubmit=ev=>{ev.preventDefault();const v=fields.map((f,i)=>$('#f'+i).value);if(cb(v)!==false)closeSheet();};}
function closeSheet(){$('#sheet').hidden=true;$('#sheet').innerHTML='';}
$('#sheet').addEventListener('click',e=>{const b=e.target.closest('[data-sh]');if(b){const f=sheetCb[b.dataset.sh][1];closeSheet();f();}else if(e.target.id==='sheet'||e.target.closest('[data-close]'))closeSheet();});

/* ---------- navigation ---------- */
function go(s,p={}){leave();stack.push({s,...p});render();}
function leave(){const r=cur();if(r.s==='chat'||r.s==='compose'){const t=$('#ta');if(r.s==='chat'&&t){if(t.value.trim())S.drafts[r.k]=t.value;else delete S.drafts[r.k];save();}if(r.s==='chat')flush();kb.hide();}}
function goBack(){if(!$('#sheet').hidden){closeSheet();return true;}if(kb.open()){kb.hide();return true;}if(stack.length>1){leave();stack.pop();render();return true;}if(cur().s!=='home'){stack=[{s:'home'}];unlocked=false;render();return true;}return false;}
const TABS=[['home','msg','Messages'],['sched','clock','Programmés'],['priv','lock','Privé'],['studio','brush','Style'],['settings','gear','Réglages']];
function render(){
  const r=cur(); paint(); api.viewing(r.s==='chat'?r.k:''); api.secure(r.s==='priv'||(r.s==='chat'&&has('priv',r.k)));
  $('#tabs').innerHTML=stack.length>1?'':TABS.map(t=>`<button data-a="tab" data-v="${t[0]}" class="${r.s===t[0]?'on':''}" ${r.s===t[0]?'aria-current="page"':''}>${ic(t[1])}${t[2]}</button>`).join('');
  view.innerHTML=''; SCR[r.s](r);
}
const head=(t,sub='',right='')=>`<header class="head">${stack.length>1?`<button class="ib" data-a="back" aria-label="Retour">${ic('back')}</button>`:logo(plateIf())}<div class="grow"><h1>${esc(t)}</h1>${sub?`<p>${esc(sub)}</p>`:''}</div>${right}</header>`;
const btn=(a,i,l,v='')=>`<button class="ib" data-a="${a}" data-v="${esc(v)}" aria-label="${l}">${ic(i)}</button>`;

function rowHtml(c){
  const d=S.drafts[c.k];
  return `<button class="row ${c.u?'new':''}" data-a="open" data-k="${esc(c.k)}" data-lp="conv">${av(c)}<span class="grow"><span class="l1"><b>${esc(nameOf(c))}</b>${has('pinned',c.k)?ic('pin','s'):''}<time>${when(c.d)}</time></span><span class="l1"><span class="sn">${d?`<span class="draft">Brouillon :</span> ${esc(d)}`:(c.o?'Vous : ':'')+esc((c.s||'').slice(0,140))}</span>${c.u?`<span class="badge">${c.u}</span>`:''}</span></span></button>`;
}
function listOf(kind){
  if(!convs)return[];
  let l=convs.filter(c=>{const p=has('priv',c.k),s=isSpam(c),a=has('archived',c.k);
    if(kind==='priv')return p; if(p)return false; if(kind==='spam')return s; if(s)return false; if(kind==='arch')return a; if(a)return false;
    return kind==='nonlus'?c.u:kind==='contacts'?c.n:kind==='inconnus'?!c.n:true;});
  if(kind==='tous')l=[...l.filter(c=>has('pinned',c.k)),...l.filter(c=>!has('pinned',c.k))];
  return l;
}
const empty=(t,p)=>`<div class="empty"><h2>${t}</h2><p>${p}</p></div>`;
const rowsOr=(l,t,p)=>convs?(l.length?l.map(rowHtml).join(''):empty(t,p)):empty('Lecture de vos SMS…','Un instant.');

const SCR={
  home(){
    const n=listOf('tous').reduce((a,c)=>a+c.u,0), F=[['tous','Tous'],['nonlus','Non lus'],['contacts','Contacts'],['inconnus','Inconnus']];
    const sc=$('#list')?.scrollTop||0;
    view.innerHTML=`<header class="head home">${logo(plateIf())}<div class="grow"><h1>KBS Messages</h1><p>${n?n+(n>1?' messages non lus':' message non lu'):'Vous êtes à jour'}</p></div>${btn('search','search','Rechercher')}${btn('homeMenu','more','Plus')}</header>
    ${isDef?'':`<button class="notice" data-a="askDefault">${ic('msg')}<span>Touchez ici pour faire de KBS Messages votre application SMS par défaut.</span></button>`}
    <div class="chips">${F.map(f=>`<button class="chip ${filter===f[0]?'on':''}" data-a="filter" data-v="${f[0]}">${f[1]}</button>`).join('')}</div>
    <div class="scroll" id="list">${rowsOr(listOf(filter),'Rien ici',filter==='tous'?'Vos conversations apparaîtront ici.':'Aucune conversation dans ce filtre.')}<div style="height:84px"></div></div>
    <button class="fab" data-a="compose">${ic('plus')}Écrire</button>`; $('#list').scrollTop=sc;
  },
  folder(r){const T={arch:['Archives','Aucune archive','Appuyez longuement sur une conversation pour l’archiver.'],spam:['Bloqués et indésirables','Rien d’indésirable','Les numéros bloqués et les inconnus filtrés par mots-clés arrivent ici, sans notification.']}[r.v];
    view.innerHTML=head(T[0])+`<div class="scroll">${rowsOr(listOf(r.v),T[1],T[2])}</div>`;},
  stars(){const l=S.stars.filter(x=>!has('priv',x.k)||unlocked);
    view.innerHTML=head('Favoris')+`<div class="scroll">${l.length?l.map(x=>`<button class="row" data-a="starMenu" data-v="${esc(x.i)}">${av({k:x.k,a:x.n,n:x.n},'sm')}<span class="grow"><span class="l1"><b>${esc(x.n)}</b><time>${when(x.d)}</time></span><span class="sn" style="white-space:normal;display:block">${esc(x.b)}</span></span></button>`).join(''):empty('Aucun favori','Appuyez longuement sur un message pour le garder ici.')}</div>`;},
  search(){view.innerHTML=head('Rechercher')+`<label class="search">${ic('search')}<input id="q" placeholder="Nom, numéro ou mot" value="${esc(q)}" aria-label="Rechercher"></label><div class="scroll" id="res"></div>`;
    const i=$('#q');i.oninput=()=>{q=i.value;clearTimeout(i.t);i.t=setTimeout(()=>{if(q.trim().length>1)api.search(q.trim());else{found=[];SCR.res();}},220);SCR.res();};i.focus();SCR.res();},
  res(){const e=$('#res');if(!e)return;const s=q.trim().toLowerCase();if(!s){e.innerHTML=empty('Cherchez dans tous vos SMS','Tapez un nom, un numéro ou un mot.');return;}
    const a=(convs||[]).filter(c=>!has('priv',c.k)&&nameOf(c).toLowerCase().includes(s)), b=found.filter(c=>!has('priv',c.k));
    e.innerHTML=[...a,...b.map(c=>({...c,u:0}))].map(rowHtml).join('')||empty('Aucun résultat','Essayez un autre mot.');},
  sched(){
    view.innerHTML=head('Programmés','Envoyés automatiquement à l’heure dite',btn('newSched','plus','Programmer un SMS'))+`<div class="scroll">${sched.length?[...sched].sort((a,b)=>a.w-b.w).map(x=>`<button class="set" data-a="schedMenu" data-v="${esc(x.id)}">${ic('clock')}<span class="grow">${esc(x.b)}<small>À ${esc(x.a.map(a=>whoIs(a)).join(', '))} · ${esc(dayN(x.w)===0?'aujourd’hui':new Date(x.w).toLocaleDateString('fr',{weekday:'long',day:'numeric',month:'long'}))} à ${hm(x.w)}${x.r?' · '+REP[x.r]:''}</small></span></button>`).join(''):empty('Aucun SMS programmé','Anniversaires, rappels, vœux : écrivez maintenant, KBS envoie à l’heure choisie.')+`<div class="btns"><button class="btn p" data-a="newSched">Programmer un SMS</button></div>`}</div>`;},
  priv(r){
    if(unlocked){view.innerHTML=head('Boîte privée','Masquée de la liste et des notifications',btn('lock','lock','Verrouiller'))+`<div class="scroll">${rowsOr(listOf('priv'),'Boîte privée vide','Appuyez longuement sur une conversation, puis « Mettre en boîte privée ».')}<button class="set" data-a="newPin">${ic('gear')}<span class="grow">Changer le code<small>4 chiffres</small></span></button></div>`;return;}
    r.pin=r.pin||'';const mk=!api.hasPin()||r.change;
    view.innerHTML=`<div class="pin">${logo(plateIf())}<h2>${mk?(r.first?'Confirmez le code':'Choisissez un code'):'Boîte privée'}</h2><div class="pd" aria-label="${r.pin.length} chiffres saisis">${[0,1,2,3].map(i=>`<i class="${i<r.pin.length?'f':''}"></i>`).join('')}</div><div class="pad">${[1,2,3,4,5,6,7,8,9,'',0,'del'].map(k=>k===''?'<span></span>':`<button data-a="digit" data-v="${k}" ${k==='del'?'aria-label="Effacer"':''}>${k==='del'?ic('del'):k}</button>`).join('')}</div></div>`;},
  compose(r){r.to=r.to||[];
    view.innerHTML=head('Nouveau message')+`<div class="chips" id="to" style="flex-wrap:wrap"></div><label class="search" style="margin-top:2px">${ic('search')}<input id="who" placeholder="Nom ou numéro" aria-label="Destinataire" autocomplete="off"></label><div class="scroll" id="who-l"></div>${composer('')}`;
    bindComposer();const w=$('#who');w.onfocus=()=>kb.hide();w.oninput=whoList;w.onkeydown=e=>{if(e.key==='Enter'&&/^\+?[\d\s().-]{3,}$/.test(w.value)){addTo(w.value.trim());}};if(r.body)$('#ta').value=r.body;whoList();},
  chat(r){
    const c={k:r.k,a:r.a,n:r.n}, letters=/[a-z]/i.test(r.a);
    view.innerHTML=`<header class="head"><button class="ib" data-a="back" aria-label="Retour">${ic('back')}</button>${av(c,'sm')}<div class="grow"><h1 style="font-size:21px">${esc(nameOf(c))}</h1><p>${esc(c.n||S.names[c.k]?r.a:(has('blocked',c.k)?'Bloqué':letters?'Expéditeur automatique':'Numéro inconnu'))}</p></div>${letters?'':btn('dial','phone','Appeler')}${btn('chatMenu','more','Options')}</header>
    <div class="chat" id="chat"></div>${letters?`<p class="count" style="padding:14px 20px">Cet expéditeur n’accepte pas de réponse.</p>`:composer(S.drafts[r.k]||r.body||'')}`;
    msgs=[];limit=200;const ph=api.image('wall'),b=$('#chat');b.className=`chat bub-${S.bubble} w-${S.wall}`;if(S.wall==='photo'&&ph)b.style.backgroundImage=`url("${ph}")`;
    atEnd=true;b.onscroll=()=>{atEnd=b.scrollHeight-b.scrollTop-b.clientHeight<60;};ro.disconnect();ro.observe(b);
    if(!letters)bindComposer(); api.msgs(r.t||0,r.a,limit); api.read(r.t||0,r.a);},
  studio(r){r.v=r.v||'themes';const T=[['themes','Thèmes'],['bulles','Bulles'],['fond','Fond'],['police','Police'],['clavier','Clavier']], g=(l,cur,a)=>`<div class="grid">${l.map(x=>`<button class="opt ${cur===x[0]?'on':''}" data-a="${a}" data-v="${esc(x[0])}">${esc(x[1])}</button>`).join('')}</div>`;
    let h='';
    if(r.v==='themes')h=`<button class="set" data-a="tg" data-v="night"><span class="grow">Thème de nuit automatique<small>${esc(themeById(S.nightTheme).name)}, de 19 h à 6 h</small></span><span class="sw ${S.night?'on':''}"></span></button><div class="grid">${THEMES.map(t=>{const v=themeVars(t);return `<button class="card ${S.theme===t.id?'on':''}" data-a="theme" data-v="${t.id}" data-lp="theme" style="${Object.keys(v).filter(k=>typeof v[k]==='string'&&k!=='id'&&k!=='name').map(k=>`--${k}:${v[k]}`).join(';')};--ring:${v.accent}"><div class="th"><div class="stitch"></div></div><div class="tb"><i></i><i class="o"></i><i style="width:40%"></i></div><span>${esc(t.name)}</span></button>`;}).join('')}</div>`;
    if(r.v==='bulles')h=g(BUBBLES,S.bubble,'bubble')+`<div class="sec"><h2>Couleur des bulles</h2></div><div class="dots">${ACCENTS.map(a=>`<button class="dot ${S.accent===a?'on':''}" style="background:${a||'var(--surface)'}" data-a="accent" data-v="${a}" aria-label="${a?'Couleur '+a:'Couleur du thème'}">${a?'':'Auto'}</button>`).join('')}</div>${themeById(S.theme).dark?'<p style="padding:0 16px 20px;color:var(--muted)">Les couleurs s’appliquent aux thèmes clairs.</p>':''}`;
    if(r.v==='fond')h=`<div class="grid">${WALLS.map(x=>`<button class="opt wall w-${x[0]} ${S.wall===x[0]?'on':''}" data-a="wall" data-v="${x[0]}">${x[1]}</button>`).join('')}</div>`;
    if(r.v==='police')h=`<label class="sec" style="display:block">Taille du texte : <b id="sz">${S.size}</b><input type="range" id="size" min="14" max="26" value="${S.size}"></label><div class="grid">${FONTS.map((x,i)=>`<button class="opt ${S.font===i?'on':''}" style='font-family:${x[1]}' data-a="font" data-v="${i}">${x[0]}</button>`).join('')}</div>`;
    if(r.v==='clavier')h=`${sw('kbt','on','Clavier KBS','Désactivé : votre clavier habituel s’ouvre',S.kb.on)}${sw('kbt','num','Rangée de chiffres','',S.kb.num)}${sw('kbt','vib','Vibration des touches','',S.kb.vib)}<div class="sec"><h2>Disposition</h2></div>${g(Object.entries(LAYOUTS).map(([k,v])=>[k,v[0]]),S.kb.layout,'layout')}<div class="sec"><h2>Style des touches</h2></div>${g(KBSTYLES,S.kb.style,'kstyle')}`;
    const sc=$('#st')?.scrollTop||0,ph=api.image('wall');
    view.innerHTML=head('Style','Tout change en direct')+`<div class="seg">${T.map(t=>`<button class="chip ${r.v===t[0]?'on':''}" data-a="stab" data-v="${t[0]}">${t[1]}</button>`).join('')}</div>${r.v==='clavier'?'<textarea id="pvk" hidden></textarea>':r.v==='themes'?'':`<div class="chat pv bub-${S.bubble} w-${S.wall}" id="pv"><div class="m first">On se voit à quelle heure ?<div class="meta">18:02</div></div><div class="m o first">À 19 h, devant la pharmacie.<div class="meta">18:04 ${ic('dbl')}</div></div></div>`}<div class="scroll" id="st">${h}</div>`;
    $('#st').scrollTop=r.keep===r.v?sc||r.sc||0:0;r.keep=r.v;
    if(S.wall==='photo'&&ph&&$('#pv'))$('#pv').style.backgroundImage=`url("${ph}")`;
    if(r.v==='clavier')kb.show($('#pvk'));else kb.hide();
    const z=$('#size');if(z)z.oninput=()=>{S.size=+z.value;$('#sz').textContent=z.value;paint();save();};},
  settings(){const sims=api.sims(), row=(a,t,s,v='')=>`<button class="set" data-a="${a}" data-v="${v}"><span class="grow">${esc(t)}<small>${esc(s)}</small></span>${ic('right')}</button>`;
    view.innerHTML=head('Réglages',S.owner)+`<div class="scroll">
    <div class="sec"><h2>Identité</h2></div>${row('owner','Nom affiché',S.owner)}${row('logoPick','Logo',api.image('logo')?'Logo choisi dans votre galerie':'Logo KBS brodé')}${row('sig','Signature',S.sig||'Aucune')}
    <div class="sec"><h2>Envoi</h2></div>${row('undo','Délai pour annuler un envoi',S.undo?S.undo+' secondes':'Envoi immédiat')}${sims.length>1?row('sim','Carte SIM',(sims.find(x=>x.id===S.sim)||{n:'Celle du téléphone'}).n):''}${sw('tg','plain','SMS économiques','Remplace les lettres comme ê ou ç et les apostrophes courbes, qui réduisent un SMS à 70 caractères',S.plain)}${row('quicks','Réponses rapides',S.quick.length+' phrases')}
    <div class="sec"><h2>Protection</h2></div>${sw('tg','hideNotif','Notifications discrètes','Cache le texte et l’expéditeur',S.hideNotif)}${row('blockedL','Numéros bloqués',S.blocked.length?S.blocked.length+' numéro(s)':'Aucun')}${row('words','Mots-clés indésirables',S.words.join(', ')||'Aucun')}
    <div class="sec"><h2>Téléphone</h2></div>${row('askDefault','Application SMS par défaut',isDef?'KBS Messages est l’application par défaut':'À activer')}${row('notif','Sonnerie et notifications','Ouvre les réglages Android')}
    <div class="sec"><h2>Sauvegarde</h2></div>${row('exportB','Sauvegarder mes SMS','Fichier non chiffré, boîte privée comprise : gardez-le en lieu sûr')}${row('importB','Restaurer une sauvegarde','Ajoute les SMS manquants')}
    <p style="padding:22px 16px 30px;color:var(--muted)">KBS Messages 1.0, créée pour ${esc(S.owner)}. Sans publicité et sans accès à Internet : vos messages restent sur ce téléphone.</p></div>`;}
};
const sw=(a,v,t,s,on)=>`<button class="set" role="switch" aria-checked="${!!on}" data-a="${a}" data-v="${v}"><span class="grow">${esc(t)}${s?`<small>${esc(s)}</small>`:''}</span><span class="sw ${on?'on':''}"></span></button>`;
const REP={day:'chaque jour',week:'chaque semaine',month:'chaque mois',year:'chaque année'};
const whoIs=a=>{const k=keyOf(a);return contacts.find(c=>keyOf(c.a)===k)?.n||S.names[k]||a;};

/* ---------- conversation ---------- */
function composer(v){const inp=S.kb.on;return `<div id="undo"></div><div class="quick" id="quick" hidden>${S.quick.map((x,i)=>`<button class="chip" data-a="useQuick" data-v="${i}">${esc(x)}</button>`).join('')}</div><div class="composer">${btn('plus','plus','Ajouter')}<div class="box"><textarea id="ta" placeholder="Votre SMS" aria-label="Votre SMS" ${inp?'inputmode="none"':''} autocapitalize="sentences">${esc(v)}</textarea>${btn('kbd','kb','Changer de clavier')}</div><button class="ib send" data-a="send" aria-label="Envoyer">${ic('send')}</button></div><div class="count" id="cnt" hidden></div>`;}
function bindComposer(){const t=$('#ta'),up=()=>{t.style.height='46px';t.style.height=Math.min(130,t.scrollHeight)+'px';const e=$('#cnt');if(!t.value){e.hidden=true;return;}const [p,l]=parts(finalText(t.value));e.hidden=false;e.innerHTML=`<span>${p} SMS</span><span>${l} caractères restants</span>`;};
  t.oninput=up;t.onfocus=()=>{if(t.inputMode==='none'){if(!kb.open()||kb.ta!==t)kb.show(t);}else kb.hide();setTimeout(bottom,60);};t.onclick=()=>{if(t.inputMode==='none'&&!kb.open())kb.show(t);};t.onkeyup=()=>kb.open()&&kb.suggest();up();}
const bottom=()=>{const c=$('#chat');if(c)c.scrollTop=c.scrollHeight;};
function rich(b){ // liens cliquables, tout le reste est échappé
  return esc(b).replace(/\bhttps?:\/\/[^\s<]+/g,u=>`<a href="#" data-a="link" data-v="${u}">${u}</a>`);}
const otp=b=>{if(!/\b(code|otp|pin|mot de passe|vérification|verification)\b/i.test(b))return null;const m=b.match(/(?:^|\D)(\d{3}[ -]?\d{3}|\d{4,8})(?!\d)/);return m?m[1].replace(/\D/g,''):null;};
const ST={sending:['clock','Envoi en cours'],sent:['check','Envoyé'],delivered:['dbl','Reçu'],failed:['warn','Échec']};
function drawMsgs(stick){const e=$('#chat');if(!e)return;let last='',prev=null;const y=e.scrollHeight-e.scrollTop;
  e.innerHTML=(more?`<button class="under" style="align-self:center" data-a="older">Messages plus anciens</button>`:'')+(msgs.length?'':`<div class="empty" style="margin:auto"><h2>Nouvelle conversation</h2><p>Écrivez votre premier message.</p></div>`)+msgs.map(m=>{const d=new Date(m.d).toDateString();let h='';if(d!==last){h=`<div class="day">${dayT(m.d)}</div>`;last=d;prev=null;}
    const f=prev!==m.o;prev=m.o;const s=ST[m.st],code=m.o?null:otp(m.b);
    return h+`<div class="m ${m.o?'o':''} ${f?'first':''} ${m.st==='failed'?'failed':''}" data-lp="msg" data-i="${esc(m.i)}" tabindex="0">${rich(m.b)}<div class="meta">${S.stars.some(x=>x.i==m.i)?ic('star'):''}${hm(m.d)}${s?`<span role="img" aria-label="${s[1]}">${ic(s[0])}</span>`:''}</div></div>${code?`<button class="under" data-a="copyV" data-v="${code}">Copier le code ${code}</button>`:''}${m.st==='failed'?`<button class="under o" data-a="retry" data-v="${esc(m.i)}">Non envoyé. Réessayer</button>`:''}`;}).join('');
  e.scrollTop=stick?e.scrollHeight:e.scrollHeight-y;}
function sendNow(p){clearInterval(p.t);api.send(p.to,p.b,S.sim);}
function flush(){if(pending){const p=pending;pending=null;sendNow(p);const u=$('#undo');if(u)u.innerHTML='';}}
function queue(to,b){flush();if(!S.undo)return api.send(to,b,S.sim);
  const p=pending={to,b,left:S.undo};const draw=()=>{const u=$('#undo');if(u)u.innerHTML=`<div class="undo"><span>Envoi dans ${p.left} s</span><button data-a="undoSend">Annuler</button></div>`;};draw();
  p.t=setInterval(()=>{if(--p.left<=0){if(pending===p)flush();else clearInterval(p.t);}else draw();},1000);}
const pause=window.KBSApp.pause=()=>{flush();const r=cur(),t=$('#ta');if(r.s==='chat'&&t){if(t.value.trim())S.drafts[r.k]=t.value;else delete S.drafts[r.k];save();}};
document.addEventListener('visibilitychange',()=>{if(document.hidden){pause();
  if(unlocked){unlocked=false;closeSheet();kb.hide();stack=[{s:'home'}];render();}}else{isDef=api.isDefault();if(cur().s!=='chat')render();}});

function whoList(){const w=$('#who');if(!w)return;const r=cur(),s=w.value.trim().toLowerCase(),num=/^\+?[\d\s().-]{3,}$/.test(w.value);
  $('#to').innerHTML=r.to.map((a,i)=>`<button class="chip on" data-a="rmTo" data-v="${i}" aria-label="Retirer ${esc(whoIs(a))}">${esc(whoIs(a))} ×</button>`).join('');$('#to').hidden=!r.to.length;
  $('#who-l').innerHTML=(num?`<button class="set" data-a="addTo" data-v="${esc(w.value.trim())}">${ic('plus')}<span class="grow">Écrire au ${esc(w.value.trim())}</span></button>`:'')+contacts.filter(c=>!s||c.n.toLowerCase().includes(s)||c.a.replace(/\s/g,'').includes(s.replace(/\s/g,''))).slice(0,80).map(c=>`<button class="set" data-a="addTo" data-v="${esc(c.a)}">${av({k:keyOf(c.a),a:c.a,n:c.n},'sm')}<span class="grow">${esc(c.n)}<small>${esc(c.a)}</small></span></button>`).join('');}
function addTo(a){const r=cur();if(!r.to.some(x=>keyOf(x)===keyOf(a)))r.to.push(a);$('#who').value='';whoList();}
function askSched(to,body){const d=new Date(Date.now()+36e5);d.setSeconds(0,0);const iso=x=>new Date(x-x.getTimezoneOffset()*6e4).toISOString().slice(0,16);
  ask('Programmer un SMS','',[...(to?[]:[{l:'Numéro du destinataire',t:'tel'}]),{l:'Message',t:'area',v:body||''},{l:'Date et heure',t:'datetime-local',v:iso(d),min:iso(new Date())},{l:'Répéter',t:'select',o:[['','Une seule fois'],...Object.entries(REP).map(([k,v])=>[k,v[0].toUpperCase()+v.slice(1)])]}],'Programmer',v=>{
    const t=to||[v.shift().trim()],w=new Date(v[1]).getTime();if(!t[0]||t[0].replace(/\D/g,'').length<3){toast('Indiquez un numéro');return false;}if(!v[0].trim()){toast('Écrivez un message');return false;}if(!(w>Date.now())){toast('Choisissez une heure à venir');return false;}
    api.schedule({a:t,b:finalText(v[0]),w,r:v[2],s:S.sim});const x=$('#ta');if(x&&to){x.value='';x.oninput();}toast('SMS programmé');});}
function setPer(k){sheet('Thème de cette conversation',[['Thème général',()=>{delete S.per[k];save();paint();}],...THEMES.map(t=>[t.name,()=>{S.per[k]=t.id;save();paint();}])]);}
function convMenu(c){const p=has('pinned',c.k),a=has('archived',c.k),v=has('priv',c.k),b=has('blocked',c.k),re=()=>render();
  sheet(nameOf(c),[[p?'Détacher':'Épingler en haut',()=>{tog('pinned',c.k,!p);re();}],...(c.u?[['Marquer comme lu',()=>api.read(c.t,c.a)]]:[]),[a?'Sortir des archives':'Archiver',()=>{tog('archived',c.k,!a);re();}],
  [v?'Sortir de la boîte privée':'Mettre en boîte privée',()=>{if(!v&&!api.hasPin()){toast('Choisissez d’abord un code');stack=[{s:'priv',then:c.k}];return render();}tog('priv',c.k,!v);re();}],
  [b?'Débloquer':'Bloquer',()=>{tog('blocked',c.k,!b);toast(b?'Numéro débloqué':'Numéro bloqué');re();}],['Supprimer la conversation',()=>delConv(c),'danger']]);}
function delConv(c){ask('Supprimer la conversation ?',`Tous les SMS échangés avec ${nameOf(c)} seront effacés définitivement du téléphone.`,[],'Supprimer',()=>{api.delThread(c.t);delete S.drafts[c.k];save();if(cur().s==='chat'){stack.pop();render();}});}
function msgMenu(m){const r=cur(),st=S.stars.some(x=>x.i==m.i);sheet('Message',[['Copier',()=>{api.copy(m.b);toast('Message copié');}],[st?'Retirer des favoris':'Ajouter aux favoris',()=>{S.stars=S.stars.filter(x=>x.i!=m.i);if(!st)S.stars.unshift({i:m.i,k:r.k,b:m.b,d:m.d,n:nameOf(r)});save();drawMsgs();}],['Transférer',()=>go('compose',{body:m.b})],['Partager',()=>api.share(m.b)],['Supprimer',()=>ask('Supprimer ce message ?','Il sera effacé définitivement du téléphone.',[],'Supprimer',()=>api.delMsg(m.i)),'danger']],m.b.length>160?m.b.slice(0,160)+'…':m.b);}
const lines=(t,sub,l,cb)=>ask(t,sub,[{l:'Un élément par ligne',t:'area',v:l.join('\n')}],'Enregistrer',v=>{cb(v[0].split('\n').map(x=>x.trim()).filter(Boolean));save();render();});
const pickC=k=>(convs||[]).find(c=>c.k===k)||found.find(c=>c.k===k);
const restudio=()=>{const r=cur();r.sc=$('#st')?.scrollTop||0;render();};

const A={
  tab(v){if(cur().s==='priv'&&v!=='priv')unlocked=false;kb.hide();stack=[{s:v}];render();}, back:()=>goBack(), filter(v){filter=v;render();}, search(){q='';found=[];go('search');},
  open(v,b){const c=pickC(b.dataset.k);if(c)go('chat',{k:c.k,a:c.a,n:c.n,t:c.t});}, compose(){go('compose');}, askDefault(){isDef?toast('KBS Messages est déjà l’application par défaut'):api.askDefault();},
  homeMenu(){sheet('KBS Messages',[['Favoris',()=>go('stars')],['Archives',()=>go('folder',{v:'arch'})],['Bloqués et indésirables',()=>go('folder',{v:'spam'})],['Tout marquer comme lu',()=>listOf('tous').filter(c=>c.u).forEach(c=>api.read(c.t,c.a))]]);},
  starMenu(v){const x=S.stars.find(s=>s.i==v);if(x)sheet(x.n,[['Copier',()=>{api.copy(x.b);toast('Message copié');}],['Retirer des favoris',()=>{S.stars=S.stars.filter(s=>s!==x);save();render();}]]);},
  newSched(){askSched(null,'');}, schedMenu(v){const x=sched.find(s=>s.id==v);if(x)sheet('SMS programmé',[['Envoyer maintenant',()=>{api.unschedule(x.id);api.send(x.a,x.b,x.s||0);toast('SMS envoyé');}],['Annuler cet envoi',()=>{api.unschedule(x.id);toast('Envoi annulé');},'danger']],x.b);},
  lock(){unlocked=false;render();}, newPin(){unlocked=false;stack=[{s:'priv',change:true}];render();},
  digit(v){const r=cur();if(v==='del')r.pin=r.pin.slice(0,-1);else if(r.pin.length<4)r.pin+=v;render();if(r.pin.length<4)return;const p=r.pin;r.pin='';
    if(!api.hasPin()||r.change){if(!r.first){r.first=p;toast('Retenez-le : il ne peut pas être récupéré');}else if(r.first===p){api.setPin(p);unlocked=true;if(r.then)tog('priv',r.then,true);r.change=r.first=r.then=null;}else{r.first=null;toast('Les deux codes sont différents');}}
    else{const x=api.checkPin(p);if(x==='ok')unlocked=true;else toast(x.startsWith('wait')?`Trop d’essais. Réessayez dans ${x.slice(5)} s`:'Code incorrect');}
    setTimeout(render,120);},
  addTo(v){addTo(v);}, rmTo(v){cur().to.splice(+v,1);whoList();},
  dial(){api.dial(cur().a);}, older(){limit+=300;api.msgs(cur().t||0,cur().a,limit);}, copyV(v){api.copy(v);toast('Code copié');},
  link(v){sheet('Ouvrir ce lien ?',[['Ouvrir dans le navigateur',()=>api.open(v)],['Copier le lien',()=>{api.copy(v);toast('Lien copié');}]],v+' — N’ouvrez que les liens d’expéditeurs que vous connaissez.');},
  retry(v){const m=msgs.find(x=>x.i==v);if(m)api.resend(m.i,cur().a,m.b,S.sim);},
  chatMenu(){const r=cur(),c=pickC(r.k)||r;sheet(nameOf(r),[['Changer le thème',()=>setPer(r.k)],...(r.n?[]:[['Donner un nom',()=>ask('Donner un nom',r.a,[{l:'Nom',v:S.names[r.k]||''}],'Enregistrer',v=>{if(v[0].trim())S.names[r.k]=v[0].trim();else delete S.names[r.k];save();render();})]]),['Copier le numéro',()=>{api.copy(r.a);toast('Numéro copié');}],['Archiver',()=>{tog('archived',r.k,true);goBack();}],[has('blocked',r.k)?'Débloquer':'Bloquer',()=>{tog('blocked',r.k,!has('blocked',r.k));render();}],['Supprimer la conversation',()=>delConv({...c,t:r.t}),'danger']]);},
  plus(){const r=cur(),t=$('#ta');sheet('Ajouter au message',[['Réponses rapides',()=>{$('#quick').hidden=false;}],['Programmer l’envoi',()=>{const to=r.s==='chat'?[r.a]:r.to;if(!to.length)return toast('Choisissez d’abord un destinataire');askSched(to,t.value);}],['Insérer un contact',()=>sheet('Quel contact ?',contacts.map(c=>[`${c.n} · ${c.a}`,()=>{put(`${c.n} : ${c.a}`);}]))],['Insérer la date et l’heure',()=>put(new Date().toLocaleString('fr',{dateStyle:'long',timeStyle:'short'}))]]);},
  useQuick(v){put(S.quick[v]);$('#quick').hidden=true;},
  kbd(){const t=$('#ta');if(t.inputMode==='none'){t.inputMode='text';kb.hide();t.blur();setTimeout(()=>t.focus(),50);toast('Clavier du téléphone');}else{t.inputMode='none';t.blur();setTimeout(()=>{t.focus();kb.show(t);},80);}},
  send(){const r=cur(),t=$('#ta');if(!isDef){api.askDefault();return;}const w=$('#who');if(w&&/^\+?[\d\s().-]{3,}$/.test(w.value))addTo(w.value.trim());
    const to=r.s==='chat'?[r.a]:r.to;if(!to.length)return toast('Choisissez un destinataire');if(!t.value.trim())return toast('Écrivez un message');const b=finalText(t.value);
    const doIt=()=>{t.value='';t.oninput();if(r.s==='chat'){delete S.drafts[r.k];save();queue(to,b);}else{kb.hide();if(to.length===1){const k=keyOf(to[0]),c=pickC(k);stack=[{s:'home'},{s:'chat',k,a:c?c.a:to[0],n:c?c.n:contacts.find(x=>keyOf(x.a)===k)?.n,t:c?c.t:0}];render();queue(to,b);}else{stack=[{s:'home'}];render();api.send(to,b,S.sim);toast(`Envoi à ${to.length} personnes`);}}};
    if(to.length>1){const n=parts(b)[0]*to.length;ask(`Envoyer à ${to.length} personnes ?`,`Chacune recevra son propre SMS : ${n} SMS seront décomptés.`,[],'Envoyer',()=>{setTimeout(doIt);});}else doIt();},
  undoSend(){const p=pending;if(!p)return;pending=null;clearInterval(p.t);$('#undo').innerHTML='';const t=$('#ta');t.value=S.sig&&p.b.endsWith('\n'+S.sig)?p.b.slice(0,-S.sig.length-1):p.b;t.oninput();},
  stab(v){cur().v=v;render();}, theme(v){S.theme=v;S.accent='';save();restudio();}, bubble(v){S.bubble=v;save();restudio();}, accent(v){S.accent=v;save();restudio();}, wall(v){if(v==='photo'){api.pick('wall');if(!api.image('wall'))return;}S.wall=v;save();restudio();}, font(v){S.font=+v;save();restudio();},
  layout(v){S.kb.layout=v;save();restudio();}, kstyle(v){S.kb.style=v;save();restudio();}, kbt(v){S.kb[v]=!S.kb[v];save();restudio();}, tg(v){S[v]=!S[v];save();const e=$('#view .scroll'),y=e.scrollTop;render();$('#view .scroll').scrollTop=y;},
  owner(){ask('Nom affiché','',[{l:'Votre nom',v:S.owner}],'Enregistrer',v=>{if(v[0].trim())S.owner=v[0].trim();save();render();});}, logoPick(){sheet('Logo',[['Choisir dans la galerie',()=>api.pick('logo')],['Remettre le logo KBS brodé',()=>api.clearImage('logo')]]);}, sig(){ask('Signature','Ajoutée à la fin de chaque SMS et comptée dans sa longueur.',[{l:'Signature',v:S.sig}],'Enregistrer',v=>{S.sig=v[0].trim();save();render();});},
  undo(){sheet('Délai pour annuler',[0,3,5,10].map(n=>[n?n+' secondes':'Envoi immédiat',()=>{S.undo=n;save();render();}]));}, sim(){sheet('Carte SIM',[{id:0,n:'Celle du téléphone'},...api.sims()].map(s=>[s.n,()=>{S.sim=s.id;save();render();}]));},
  quicks(){lines('Réponses rapides','',S.quick,l=>S.quick=l);}, words(){lines('Mots-clés indésirables','Un SMS d’inconnu contenant l’un de ces mots est rangé sans notification.',S.words,l=>S.words=l);}, blockedL(){go('folder',{v:'spam'});},
  notif(){api.notif();}, exportB(){api.exportB();}, importB(){api.importB();}
};
function put(s){const t=$('#ta');t.value+=(t.value&&!/\s$/.test(t.value)?' ':'')+s;t.oninput();}
let lpT,lpDone=0;
const LP={conv:e=>{const c=pickC(e.dataset.k);if(c&&cur().s!=='search')convMenu(c);},msg:e=>{const m=msgs.find(x=>x.i==e.dataset.i);if(m)msgMenu(m);},theme:e=>sheet(themeById(e.dataset.v).name,[['Utiliser ce thème',()=>A.theme(e.dataset.v)],['Utiliser comme thème de nuit',()=>{S.nightTheme=e.dataset.v;S.night=true;save();restudio();}]])};
view.addEventListener('pointerdown',e=>{const b=e.target.closest('[data-lp]');clearTimeout(lpT);if(!b)return;const x=e.clientX,y=e.clientY;lpT=setTimeout(()=>{lpDone=Date.now();LP[b.dataset.lp](b);},460);const mv=v=>{if(Math.hypot(v.clientX-x,v.clientY-y)>9){clearTimeout(lpT);removeEventListener('pointermove',mv);}};addEventListener('pointermove',mv);addEventListener('pointerup',()=>removeEventListener('pointermove',mv),{once:true});});
for(const t of ['pointerup','pointercancel'])addEventListener(t,()=>clearTimeout(lpT));
document.addEventListener('contextmenu',e=>{if(!e.target.closest('input,textarea'))e.preventDefault();});
document.addEventListener('click',e=>{if(Date.now()-lpDone<700){lpDone=0;e.stopPropagation();e.preventDefault();}},true);
document.addEventListener('keydown',e=>{if(e.key==='Escape')goBack();if(e.key==='Enter'&&e.target.dataset?.lp==='msg')LP.msg(e.target);});
view.addEventListener('mousedown',e=>{if(e.target.closest('.composer button,.quick button'))e.preventDefault();});
$('#app').addEventListener('click',e=>{const b=e.target.closest('[data-a]');if(b){e.preventDefault();A[b.dataset.a](b.dataset.v,b);}});

let atEnd=true;const ro=new ResizeObserver(()=>{if(atEnd)bottom();});
/* ---------- événements ---------- */
on('convs',l=>{convs=l;const r=cur();if(r.s==='chat'&&!r.t){const c=pickC(r.k);if(c)r.t=c.t;}if(['home','folder'].includes(r.s)||(r.s==='priv'&&unlocked))render();else if(r.s==='search')SCR.res();});
on('msgs',d=>{const r=cur();if(r.s!=='chat'||d.k!==r.k)return;const e=$('#chat'),stick=!msgs.length||e.scrollHeight-e.scrollTop-e.clientHeight<140;if(d.t)r.t=d.t;msgs=d.list;more=d.more;kb.learn(msgs);drawMsgs(stick);});
on('changed',()=>{api.convs();const r=cur();if(r.s==='chat'){api.msgs(r.t||0,r.a,limit);if(!document.hidden)api.read(r.t||0,r.a);}});
on('found',l=>{found=l;SCR.res();}); on('contacts',l=>{contacts=l;whoList();if(cur().s==='sched')render();});
on('sched',()=>{sched=api.sched();if(cur().s==='sched')render();});
on('image',d=>{if(d.k==='wall'&&api.image('wall')){S.wall='photo';save();}render();});
on('default',b=>{isDef=b;if(cur().s!=='chat'&&cur().s!=='compose')render();api.convs();api.contacts();});
on('toast',toast); on('restored',()=>location.reload());
on('open',o=>{const k=keyOf(o.a);leave();unlocked=unlocked&&has('priv',k);if(has('priv',k)&&!unlocked){stack=[{s:'priv'}];return render();}const c=pickC(k);stack=[{s:'home'},o.a?{s:'chat',k,a:c?c.a:o.a,n:c?c.n:o.n||null,t:c?c.t:0,body:o.b}:{s:'compose',body:o.b}];render();});
render(); api.convs(); api.contacts(); api.ready();
