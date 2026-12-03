/* medslave · feed.js: Reels Mode's home feed. The app (Feed.kt) makes the accounts, posts, stories and profiles from the deck and
   hands them over through R.*; this draws them. Posts and stories show cards' answers (face.js).
   App.more(): near the end of the posts, the app sends more (R.posts). App.refresh(): pulled to refresh (R.refreshed).
   App.com(handle, n) / App.share(): the app's comment and share sheets. App.story(open): the story viewer opened or closed (the app
   hides its bottom bar). App.seen(account): its story was watched. App.imp(). App.settings() / App.credits(): the gear and the logo.
   App.profile(account) → R.profile, App.pmore() → R.pposts, App.pfOpen(open), App.saved() → R.profile (saved.cards), App.save(id, o, on).
   App.hide(id, o, text, path): a post's menu › Hide. App.block(account): Block (a profile's ⋯ or a post's menu) hides every subject the
   account posts; the app answers with R.blocked(names).
   App.play(song) / App.mute(): the song of whatever post or story is on screen, by "title · artist" ('' for none).
   The search view: App.srOpen(open), App.search(query, decks, tags, seq) → R.sres, App.smore(seq) → R.sres (more), App.strees() → R.strees */
const A_=window.App||{more(){},com(){},share(){},story(){},seen(){},imp(){},settings(){},credits(){},refresh(){},profile(){},pmore(){},pfOpen(){},saved(){},save(){},hide(){},note(){},block(){},follow(){},rects(){},play(){},mute(){},srOpen(){},search(){},smore(){},strees(){}};
const F={acc:[],posts:[],groups:[],wait:false,saved:new Set()};
function fitX(){document.querySelectorAll('.f-pb').forEach(clip)}   /* face.js calls it after MathJax and after an MCQ's explanation opens: posts re-check their 'more' */
const ESC=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/"/g,'&quot;');
const SVG=(p,a='')=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"${a}>${p}</svg>`;
const ICN={pen:'<path d="M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z"/><path d="m15 5 4 4"/>',drop:'<path d="M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5S5 13 5 15a7 7 0 0 0 7 7"/>',timer:'<line x1="10" x2="14" y1="2" y2="2"/><line x1="12" x2="15" y1="14" y2="11"/><circle cx="12" cy="14" r="8"/>',ban:'<circle cx="12" cy="12" r="10"/><path d="M4.929 4.929 19.07 19.071"/>',dots:'<circle cx="12" cy="5" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="12" cy="19" r="1"/>',stop:'<path d="M2.586 16.726A2 2 0 0 1 2 15.312V8.688a2 2 0 0 1 .586-1.414l4.688-4.688A2 2 0 0 1 8.688 2h6.624a2 2 0 0 1 1.414.586l4.688 4.688A2 2 0 0 1 22 8.688v6.624a2 2 0 0 1-.586 1.414l-4.688 4.688a2 2 0 0 1-1.414.586H8.688a2 2 0 0 1-1.414-.586z"/><path d="M8 12h8"/>',heart:'<path d="M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5"/>',
 com:'<path d="M2.992 16.342a2 2 0 0 1 .094 1.167l-1.065 3.29a1 1 0 0 0 1.236 1.168l3.413-.998a2 2 0 0 1 1.099.092 10 10 0 1 0-4.777-4.719"/>',send:'<path d="M10.03 15.76a3 3 0 0 0-1.8-1.8l-5.71-2.08a1 1 0 0 1 .1-1.8l17-7a1 1 0 0 1 1.3 1.3l-7 17a1 1 0 0 1-1.86-.04z"/><path d="M20.7 3.3 9.34 14.66"/>',save:'<path d="M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1-1.496.868l-4.512-2.578a2 2 0 0 0-1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2-2z"/>',
 cal:'<path d="M8 2v3"/><path d="M16 2v3"/><rect x="3" y="3" width="18" height="18" rx="2"/><path d="M3 9h18"/><path d="M8 13h.01"/><path d="M12 13h.01"/><path d="M16 13h.01"/><path d="M8 17h.01"/><path d="M12 17h.01"/><path d="M16 17h.01"/>'};
const fmt=n=>n>=1e6?(n/1e6).toFixed(1).replace(/\.0$/,'')+'M':n>=1e4?Math.round(n/1e3)+'K':n>=1e3?(n/1e3).toFixed(1).replace(/\.0$/,'')+'K':''+n;
const cap1=t=>String(t).charAt(0).toUpperCase()+String(t).slice(1);   /* "3 hours ago": a capital first letter, no all-caps */
const RM=()=>matchMedia('(prefers-reduced-motion:reduce)').matches;
/* accounts: the deck's (0…), daily.heatmap (-1), saved.cards (-2), countdown.timer (-3: now and then a post of the days to the next
   exam, and a story at the back of the row), hydration.break (-4: now and then a reminder to drink water) */
const HACC={h:'daily.heatmap',c:'#a6e3a1',ic:ICN.cal},SACC={h:'Saved Cards',c:'#b4befe',ic:ICN.save},CACC={h:'countdown.timer',c:'#fab387',ic:ICN.timer},YACC={h:'hydration.break',c:'#89dceb',ic:ICN.drop};
const SPN={'-3':'Countdown timer','-4':'Hydration break'};   /* the blockable special accounts' entries in the hidden subjects (Feed.kt CD_NAME, HY_NAME) */
const accOf=a=>a==-1?HACC:a==-2?SACC:a==-3?CACC:a==-4?YACC:F.acc[a];
const cdHTML=(p,x='')=>`<div class="f-cd${x}"><b>${(+p.cd).toLocaleString()}</b><small>day${p.cd==1?'':'s'} until ${ESC(p.exam)}</small></div>`;
/* an account's avatar: its colour, two diagonal waves over it (each a further hue step round the wheel), the icon on top */
function hueStep(hex,dh){const n=parseInt(String(hex).slice(1),16);if(isNaN(n))return hex;let r=(n>>16&255)/255,g=(n>>8&255)/255,b=(n&255)/255;
 const mx=Math.max(r,g,b),mn=Math.min(r,g,b),l=(mx+mn)/2,d=mx-mn;let h=0,s=0;
 if(d){s=d/(1-Math.abs(2*l-1));h=mx==r?((g-b)/d)%6:mx==g?(b-r)/d+2:(r-g)/d+4;h*=60}
 return `hsl(${((h+dh)%360+360)%360} ${Math.round(s*100)}% ${Math.round(l*100)}%)`}
const WAVE=y=>`M-40 ${y}C-15 ${y-12} 5 ${y+12} 30 ${y}S75 ${y-12} 100 ${y}S145 ${y+12} 170 ${y}V200H-40Z`;
/* the avatar's waves as a background (for text: hydration.break's "Wait!" is filled with its account's colour and waves) */
const waveBg=a=>`url('data:image/svg+xml,${encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" preserveAspectRatio="none"><rect width="100" height="100" fill="${a.c}"/><g transform="rotate(-28 50 50)"><path d="${WAVE(52)}" fill="${hueStep(a.c,22)}"/><path d="${WAVE(76)}" fill="${hueStep(a.c,44)}"/></g></svg>`)}')`;
const avatar=(a,x='')=>`<span class="f-av${x}" style="background:${a.c}"><svg class="f-wv" viewBox="0 0 100 100" preserveAspectRatio="none"><g transform="rotate(-28 50 50)"><path d="${WAVE(52)}" fill="${hueStep(a.c,22)}"/><path d="${WAVE(76)}" fill="${hueStep(a.c,44)}"/></g></svg>${SVG(a.ic)}</span>`;
function reviewHTML(n,o){cur={n,o};stage=1;FL=false;return `<div class="wrap"><div class="tinder-swipe tinder-swipe--answer">${face(true)}</div></div>`}   /* a story: as the reviewer draws it */
function answerHTML(n,o){cur={n,o};stage=1;FL=false;EXIN=true;const tg=SET.tags;SET.tags=false;const h=face(true);SET.tags=tg;EXIN=false;   /* no tags on a post: its caption has them as hashtags */
 return h.replace(/^(<div class="prettify-flashcard[^"]*">)<div class="prettify-deck">[\s\S]*?<\/div>(?:<hr[^>]*>|<div class="prettify-divider[^"]*"><\/div>)/,'$1')}   /* a post: no deck path on the card */
function settle(el){imgs(el);mj(el);el.querySelectorAll('.f-pb').forEach(clip);subs(el)}
function clip(b){if(b.classList.contains('open')||b.closest('#srl'))return;   /* a search hit is never folded: its cards show in full */
 /* a carousel whose cards don't all fit drops to its first card (with 'more' if that needs it) */
 if(b.querySelector('.f-car')){const el=b.closest('.f-post'),p=el&&postOf(el);if([...b.querySelectorAll('.f-sl>.prettify-flashcard')].some(c=>c.scrollHeight>c.clientHeight+2)&&p){p.single=true;el.__s=0;el.querySelector('.f-dots')?.remove();b.innerHTML=bodyHTML(p);imgs(b);mj(b)}else return}
 const c=b.querySelector('.prettify-flashcard');b.classList.toggle('clip',!!c&&c.scrollHeight>c.clientHeight+2)}
/* ---- carousels: the post's cards side by side, swiped with snapping, dots under it; all as tall as the tallest, a shorter card's
   question and answer centred in it (the extra room split above and below) */
const CHEV='<div class="f-pmore"><button class="mcq-chev" aria-label="Show more"><svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg></button></div>';
const slides=p=>p.single||!p.more||!p.more.length?[{n:p.n,o:p.o}]:[{n:p.n,o:p.o}].concat(p.more);
const mid=h=>h.replace(/^(<div class="prettify-flashcard[^"]*">)([\s\S]*)(<\/div>)$/,'$1<div class="f-mid">$2</div>$3');
function bodyHTML(p){if(p.day)return dayHTML(p);if(p.cd!=null)return cdHTML(p);if(p.hy)return `<div class="f-cd f-hy"><b class="f-wave" style="--c:${YACC.c};background-image:${waveBg(YACC)}">Wait!</b><span>Have you hydrated yourself? Go take a sip of water right now.</span></div>`;const s=slides(p);if(s.length<2)return answerHTML(p.n,p.o)+CHEV;
 return `<div class="f-car">${s.map(c=>`<div class="f-sl">${mid(answerHTML(c.n,c.o))}</div>`).join('')}</div>`}
const cardAt=(el,p)=>slides(p)[Math.min(el.__s||0,slides(p).length-1)];   /* the card on show (hide and save act on it) */
document.addEventListener('scroll',e=>{const c=e.target;if(!c.classList||!c.classList.contains('f-car'))return;const el=c.closest('.f-post'),p=el&&postOf(el);if(!p)return;
 const i=Math.round(c.scrollLeft/Math.max(1,c.clientWidth));if(i===el.__s)return;el.__s=i;
 el.querySelectorAll('.f-dots i').forEach((d,k)=>d.classList.toggle('on',k===i));const sv=el.querySelector('.f-sv'),k=cardAt(el,p);if(sv&&k.n)sv.classList.toggle('on',F.saved.has(k.n[0]+':'+k.o))},true);
document.addEventListener('load',e=>{if(e.target.tagName!='IMG')return;ioBox(e.target);const b=e.target.closest('.f-pb');if(b)clip(b)},true);
const FD=$('#feed'),PFE=$('#pf');

/* ---- the line under an account name: the song (♪) and the card's directory take turns, sliding over each other every few seconds;
   a line too long for its space scrolls (a marquee) with its edges faded. tapping it mutes or unmutes */
const dir=n=>(DATA.paths[n[2]]||'').split(' › ').join(' · ');
function subHTML(items){items=items.filter(Boolean);if(!items.length)return'';
 return `<span class="f-sub${items.length>1?' two':''}">${items.map((t,i)=>`<span class="f-si2${i?'':' on'}"><span class="f-mq">${ESC(t)}</span></span>`).join('')}</span>`}
function subs(el){el.querySelectorAll('.f-si2').forEach(s=>{const m=s.firstElementChild,o=m.scrollWidth-s.clientWidth;s.classList.toggle('mq',o>2);if(o>2)m.style.setProperty('--mq',-(o+24)+'px')})}
setInterval(()=>{if(RM())return;document.querySelectorAll('.f-sub.two').forEach(s=>{const a=s.children,i=a[0].classList.contains('on')?1:0;a[i].classList.add('on');a[1-i].classList.remove('on')})},3800);

/* ---- posts (the feed's, a profile's): data-i is the post's place: a number (the feed), p<i> (the open profile), h (the heatmap post) */
const postOf=el=>{const i=el.dataset.i;return i=='h'?F.hp:i[0]=='p'?PF.list[+i.slice(1)]:i[0]=='s'?SR.list[+i.slice(1)]:F.posts[+i]};   /* s<i>: a search hit */
const isSaved=p=>p.n&&F.saved.has(p.n[0]+':'+p.o);
const dotsHTML=p=>slides(p).length>1?`<div class="f-dots">${slides(p).map((_,k)=>`<i${k?'':' class="on"'}></i>`).join('')}</div>`:'';
const hashtags=(c,ex)=>ESC(c).replace(/#[^\s#]+/g,m=>`<span class="f-tag${ex&&ex.includes(m)?' f-ex':''}">${m}</span>`);   /* ex: exam hashtags (a slight accent tint) */
const actions=p=>`${dotsHTML(p)}<div class="f-pa"><button class="f-lk${p.liked?' on':''}" aria-label="Like">${SVG(ICN.heart)}<span class="f-lkn">${fmt(p.likes+(p.liked?1:0))}</span></button><button class="f-cm" aria-label="Comments">${SVG(ICN.com)}<span>${fmt(p.coms)}</span></button><button class="f-sh" aria-label="Share">${SVG(ICN.send)}</button>${p===F.hp?'':`<button class="f-sv${isSaved(p)?' on':''}" aria-label="Save">${SVG(ICN.save)}</button>`}</div>`;
function postHTML(p,i){const a=accOf(p.a);return `<article class="f-post${p.sr?' f-spost':''}" data-i="${i}">
<header class="f-ph">${avatar(a)}<span class="f-pn"><b>${ESC(a.h)}</b>${subHTML([p.st&&'♪ '+p.st,p.n&&dir(p.n)])}</span>${p.sr?`<button class="f-sv${isSaved(p)?' on':''}" aria-label="Save">${SVG(ICN.save)}</button>`:''}${p.n||SPN[p.a]?`<button class="f-more" aria-label="More">${SVG(ICN.dots)}</button>`:''}</header>
<div class="f-pb f-load">${skel()}</div>
${p.sr?dotsHTML(p):actions(p)}
${p.cap?`<div class="f-pc"><b>${ESC(a.h)}</b> ${hashtags(p.cap,p.ex)}</div>`:''}
${p.cm.length?`<div class="f-pv f-cm">View all ${fmt(p.coms)} comments</div>`:''}
${p.cm.map(([u,t])=>`<div class="f-pc f-cmt"><b>${ESC(u)}</b> ${ESC(t)}</div>`).join('')}
${p.t?`<div class="f-pt">${ESC(cap1(p.t))}</div>`:''}</article>`}

/* ---- the heatmap post: always first, from daily.heatmap. answers revealed per day (the app's medslave:activity), one block per month,
   Monday-first weeks, today at the right end; a tap on a day shows its count. caption: today and the streak */
const HM=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'],dk=d=>d.getFullYear()+'-'+String(d.getMonth()+1).padStart(2,'0')+'-'+String(d.getDate()).padStart(2,'0');
F.hp={a:-1,likes:0,coms:0,liked:false,cm:[]};let HJ='',ACT={};
const hmMax=m=>Math.max(0,...Object.values(m).map(Number).filter(isFinite));
/** one month's block: y, mo (0-11), its days up to last; the ringed day is `ring` */
function monthBlock(m,mx,y,mo,last,ring){let g='<i class="f"></i>'.repeat((new Date(y,mo,1).getDay()+6)%7);
 for(let d=1;d<=last;d++){const k=dk(new Date(y,mo,d)),c=+m[k]||0,l=c&&mx?Math.max(1,Math.ceil(4*c/mx)):0;g+=`<i class="l${l}${k==ring?' t':''}" data-k="${k}" data-c="${c}"></i>`}
 return `<div class="f-mb"><b>${HM[mo]}${mo?'':' '+y}</b><div class="f-hg">${g}</div></div>`}
function heatGrid(m){const t=new Date(),mx=hmMax(m);let o='';
 for(let i=11;i>=0;i--){const f=new Date(t.getFullYear(),t.getMonth()-i,1),y=f.getFullYear(),mo=f.getMonth();o+=monthBlock(m,mx,y,mo,i?new Date(y,mo+1,0).getDate():t.getDate(),dk(t))}return o}
function heatCap(m){const t=new Date();let n=+m[dk(t)]||0,s=0;const d=new Date(t);if(!n)d.setDate(d.getDate()-1);while(+m[dk(d)]>0){s++;d.setDate(d.getDate()-1)}
 return (n?`${n} card${n==1?'':'s'} today`:'no cards yet today')+(s>1?` · ${s}-day streak 🔥`:'')+' #consistency #dailygrind'}
function heatPost(m){const p=F.hp,a=HACC;if(!p.likes){p.likes=800+Math.random()*40000|0;p.coms=20+Math.random()*900|0}
 return `<article class="f-post" data-i="h"><header class="f-ph">${avatar(a)}<span class="f-pn"><b>${a.h}</b></span></header>
<div class="f-hmb"><div class="f-hm">${heatGrid(m)}</div><div class="f-hmt"></div></div>${actions(p)}
<div class="f-pc"><b>${a.h}</b> ${hashtags(heatCap(m))}</div>
${p.cm.length?`<div class="f-pv f-cm">View all ${fmt(p.coms)} comments</div>`:''}${p.cm.map(([u,t])=>`<div class="f-pc f-cmt"><b>${ESC(u)}</b> ${ESC(t)}</div>`).join('')}<div class="f-pt">Today</div></article>`}
function heat(m){ACT=m||{};if(!F.acc.length){$('#posts [data-i="h"]')?.remove();HJ='';return}   /* no deck: no heatmap post */
 const j=JSON.stringify(ACT);if(j==HJ&&$('#posts [data-i="h"]'))return;HJ=j;const old=$('#posts [data-i="h"]'),t=document.createElement('div');t.innerHTML=heatPost(ACT);const el=t.firstElementChild;
 old?old.replaceWith(el):$('#posts').prepend(el);const h=el.querySelector('.f-hm');h.scrollLeft=h.scrollWidth}
document.addEventListener('click',e=>{const c=e.target.closest('.f-hg i[data-k]');if(!c)return;c.parentElement.querySelector('i.sel')?.classList.remove('sel');c.classList.add('sel');
 const d=new Date(c.dataset.k+'T00:00'),n=+c.dataset.c,t=c.closest('.f-post')?.querySelector('.f-hmt');
 if(t)t.textContent=d.toLocaleDateString(undefined,{weekday:'short',day:'numeric',month:'short',year:'numeric'})+' · '+n+' card'+(n==1?'':'s')+' done'});

/* ---- "online" loading: a post's card starts as a shimmering placeholder and turns up after a believable delay, mostly .2–.9s, now
   and then up to ~2s, once it scrolls near; more posts take a moment too. it's all local, it just shouldn't look it */
const LAG=()=>F.nofake?0:Math.random()<.15?900+Math.random()*1300:200+Math.random()*700;   /* no fake loading (Settings › Appearance): straight away */
function skel(){const w=[[86,64,72],[78,92,58,66],[70,88],[90,60,80,50]][Math.random()*4|0];
 return `<div class="f-sk" style="min-height:${120+Math.random()*110|0}px">${w.map(x=>`<i style="width:${x}%"></i>`).join('')}</div>`}
function arrive(b){if(b.dataset.t)return;b.dataset.t=1;const el0=b.closest('.f-post');setTimeout(()=>{const el=b.closest('.f-post');if(!el)return;const p=postOf(el);if(!p)return;
 b.classList.remove('f-load');b.innerHTML=bodyHTML(p);b.classList.add('f-in');settle(el)},el0&&el0.dataset.i=='p0'?0:LAG())}   /* the card a profile was opened from is there at once */
const near=root=>new IntersectionObserver(es=>es.forEach(e=>{if(e.isIntersecting){e.target.__o.unobserve(e.target);arrive(e.target)}}),{root,rootMargin:'300px 0px'});
const NEAR=near(FD);
function watch(e){if(!e.querySelector)return;const b=e.querySelector('.f-pb.f-load');if(b){if(e.closest('#pf,#sr'))arrive(b);else{b.__o=NEAR;NEAR.observe(b)}}if(e.classList.contains('f-post'))SEEN.observe(e)}   /* a profile's few posts (and search hits) load straight away (each after its delay) */
function addPosts(l){const box=$('#posts'),at=F.posts.length;F.posts.push(...l);box.querySelector('.f-loadmore')?.remove();
 const t=document.createElement('div');t.innerHTML=l.map((p,k)=>postHTML(p,at+k)).join('')+(l.length?'<div class="f-loadmore"><i class="lg"></i></div>':'');
 const els=[...t.children];els.forEach(e=>box.appendChild(e));els.forEach(watch);F.wait=false;els.forEach(subs)}   /* only the new posts' song lines are measured */

/* ---- the buttons */
function kick(b){b.classList.remove('go');void b.offsetWidth;b.classList.add('go')}   /* restarts a button's one-shot animation */
function like(el,p,v){p.liked=v;const b=el.querySelector('.f-lk');b.classList.toggle('on',v);b.classList.remove('pop','unpop');void b.offsetWidth;b.classList.add(v?'pop':'unpop');el.querySelector('.f-lkn').textContent=fmt(p.likes+(v?1:0))}
let LT=0,LX=null;
/* a post's menu (the three dots): Hide keeps the card out of posts, stories and reels (Settings › Hidden cards brings it back) */
function menuClose(){document.querySelectorAll('.f-menu').forEach(m=>m.remove())}
const plain=n=>{const d=document.createElement('div');d.innerHTML=String(n[4][0]||'').replace(/<ol class="mcq"[\s\S]*?<\/ol>/,'').replace(/\{\{c\d+::([\s\S]*?)(::[\s\S]*?)?\}\}/g,'$1').replace(/<br\s*\/?>/gi,' ');return d.textContent.replace(/\s+/g,' ').trim().slice(0,160)};
function hidePost(p){const k=p.n[0]+':'+p.o;A_.hide(String(p.n[0]),p.o,plain(p.n),dir(p.n));
 dropPosts(q=>q.n&&slides(q).some(c=>c.n[0]+':'+c.o==k))}   /* any post with that card, a carousel's too */
/* Block: the app hides the account's subjects and sends them back (R.blocked); a profile of it closes */
function blockAcc(ai){menuClose();if(ai<0&&!SPN[ai])return;A_.block(ai);if(PF.on&&PF.a==ai)pfClose()}
const subj=n=>(DATA.paths[n[2]]||'').split(' › ')[0];   /* a card's subject: the first part of its deck path */
/* posts for which test(post) holds fold away */
function dropPosts(test){document.querySelectorAll('.f-post').forEach(x=>{const q=postOf(x);if(!q||!(q.n||SPN[q.a])||!test(q))return;
  if(RM()){x.remove();return}x.style.height=x.offsetHeight+'px';x.style.overflow='hidden';void x.offsetHeight;x.classList.add('f-gone');x.style.height='0px';setTimeout(()=>x.remove(),380)})}
/* whether the post's menu was open when the finger went down on its dots: a press can scroll a hair and close it first, and the tap
   would then open it again. a second tap on the dots closes it */
let MENU_AT_DOWN=null;document.addEventListener('pointerdown',e=>{const mo=e.target.closest&&e.target.closest('.f-more'),el=mo&&mo.closest('.f-post');MENU_AT_DOWN=el&&el.querySelector('.f-menu')?el:null},true);
document.addEventListener('scroll',menuClose,true);
function postClick(e){if(!e.target.closest('.f-menu,.f-more'))menuClose();const el=e.target.closest('.f-post');if(!el)return;const p=postOf(el);if(!p)return;const a=accOf(p.a);
 const mo=e.target.closest('.f-more');if(mo){const open=MENU_AT_DOWN===el||el.querySelector('.f-menu');MENU_AT_DOWN=null;menuClose();if(!open){el.insertAdjacentHTML('beforeend',`<div class="f-menu">${p.n?`<button class="f-hide f-nt">${SVG(ICN.pen)}<span>${NOTES[cardAt(el,p).n[0]]?'Edit':'Add'} note</span></button>`:''}${p.n?`<button class="f-hide">${SVG(ICN.stop)}<span>Hide</span></button>`:''}${p.a>=0||SPN[p.a]?`<button class="f-hide f-block">${SVG(ICN.ban)}<span>Block</span></button>`:''}</div>`)}return}
 if(e.target.closest('.f-nt')){menuClose();return A_.note(String(cardAt(el,p).n[0]))}
 if(e.target.closest('.f-block'))return blockAcc(p.a);
 if(e.target.closest('.f-hide')){menuClose();return hidePost(cardAt(el,p))}
 if(e.target.closest('.f-ph .f-av,.f-ph .f-pn b')&&!(p.sr&&document.body.classList.contains('sr-noprof')))return openAccount(p);
 if(e.target.closest('.f-sub'))return p.sr?undefined:A_.mute();   /* a search hit's line is its deck path: no song to mute */
 if(e.target.closest('.f-lk'))return like(el,p,!p.liked);
 const cm=e.target.closest('.f-pa .f-cm'),sh=e.target.closest('.f-sh'),sv=e.target.closest('.f-sv');
 if(cm){kick(cm);return setTimeout(()=>A_.com(a.h,p.coms),RM()?0:160)}
 if(e.target.closest('.f-pv.f-cm'))return A_.com(a.h,p.coms);
 if(sh){kick(sh);return setTimeout(()=>A_.share(),RM()?0:260)}
 if(sv){kick(sv);if(!p.n)return sv.classList.toggle('on');const cc=cardAt(el,p),k=cc.n[0]+':'+cc.o,on=!F.saved.has(k);on?F.saved.add(k):F.saved.delete(k);A_.save(String(cc.n[0]),cc.o,on);
  document.querySelectorAll('.f-post').forEach(x=>{const q=postOf(x);if(q&&q.n){const c2=cardAt(x,q);if(c2.n[0]+':'+c2.o==k)x.querySelector('.f-sv').classList.toggle('on',on)}});return}
 const b=e.target.closest('.f-pb');if(!b)return;
 if(e.target.closest('.f-pmore')){b.classList.toggle('open');return}   /* the chevron opens a long post and folds it again */
 if(p.sr)return;const now=Date.now();if(now-LT<320&&LX===el){LT=0;const h=document.createElement('i');h.className='f-burst';h.innerHTML=SVG(ICN.heart);b.appendChild(h);setTimeout(()=>h.remove(),900);if(!p.liked)like(el,p,true)}else{LT=now;LX=el}}
$('#posts').addEventListener('click',postClick);$('#pfl').addEventListener('click',postClick);$('#srl').addEventListener('click',postClick);
FD.addEventListener('scroll',()=>{{const t=$('.f-top'),st=$('.f-stories');if(t&&st)t.classList.toggle('sc',st.getBoundingClientRect().bottom<=t.getBoundingClientRect().bottom+1)}if(!F.wait&&F.posts.length&&FD.clientHeight+FD.scrollTop>FD.scrollHeight-FD.clientHeight*1.5){F.wait=true;F.asked=Date.now();A_.more()}},{passive:true});
$('#eimp').onclick=()=>A_.imp();$('#wm').onclick=()=>A_.credits();{const w=$('#wm');w.addEventListener('pointerdown',()=>w.classList.add('pr'));['pointerup','pointercancel','pointerleave'].forEach(t=>w.addEventListener(t,()=>w.classList.remove('pr')))}$('#gear').onclick=()=>A_.settings();$('#arch').onclick=()=>{PF.first=null;A_.saved()};

/* ---- pull to refresh: dragging down from the top pulls the stories and posts down with a circular arrow that turns as it comes;
   let go past PULL and it spins while a new set of posts loads (the stories and the heatmap post stay) */
const PULL=70,PTR={y:null,d:0,busy:false};
function ptrSet(d,anim){const k=[$('#stories'),$('#posts'),$('#empty')],p=$('#ptr');PTR.d=d;
 k.forEach(e=>{e.style.transition=anim?'transform .3s cubic-bezier(.2,.8,.2,1)':'none';e.style.transform=d?`translateY(${d}px)`:''});
 p.style.transition=anim?'opacity .3s,transform .3s cubic-bezier(.2,.8,.2,1)':'none';p.style.opacity=Math.min(1,d/PULL);p.style.transform=`translate(-50%,${Math.min(d,PULL)*.55}px) rotate(${d*3}deg)`}
FD.addEventListener('touchstart',e=>{PTR.y=!PTR.busy&&FD.scrollTop<=0&&e.touches.length==1?e.touches[0].clientY:null},{passive:true});
FD.addEventListener('touchmove',e=>{if(PTR.y==null)return;const dy=e.touches[0].clientY-PTR.y;if(dy<=0){if(PTR.d)ptrSet(0);return}
 if(e.cancelable)e.preventDefault();ptrSet(Math.min(130,dy*.5))},{passive:false});
FD.addEventListener('touchend',()=>{if(PTR.y==null)return;PTR.y=null;if(PTR.d<PULL)return ptrSet(0,true);
 PTR.busy=true;PTR.t=Date.now();ptrSet(PULL,true);$('#ptr').classList.add('spin');A_.refresh()});

/* ---- songs: about 80% of posts and stories have one. the song plays for the post most in view (or the story on screen) */
const VIS=new Map(),SEEN=new IntersectionObserver(es=>{es.forEach(e=>VIS.set(e.target,e.intersectionRatio));tune()},{threshold:[0,.25,.5,.75,1]});
let SONG=null;
function tune(){let s='';
 if(SV.on){const it=SV.list[SV.g]?.items[SV.i];s=it&&it.s||''}
 else{let best=null,r=.45;VIS.forEach((v,el)=>{if(!el.isConnected){VIS.delete(el);return}if((el.closest('#pf')?1:el.closest('#sr')?2:0)!=(PF.on?1:SR.on?2:0))return;   /* only the page on top: a profile, the search view or the feed */if(v>r){r=v;best=el}});
  const p=best&&postOf(best);s=p&&p.s||''}
 if(s!==SONG){SONG=s;A_.play(s)}}

/* ---- stories: the row of accounts (unwatched first), and the viewer (one page per account, swiped sideways; tap right / left for the
   next / previous story, hold to pause; each runs DUR ms). profiles' highlights play in the same viewer */
const SV={g:0,i:0,el:0,last:0,hold:false,raf:0,on:false,DUR:8000,list:[],src:''};
function rings(){if(!SV.on)F.groups.sort((a,b)=>a.seen-b.seen);   /* unwatched first (a stable sort keeps the rest in order) */
 $('#stories').innerHTML=F.groups.map((g,i)=>{const a=accOf(g.a);return `<button class="f-st" data-g="${i}"><span class="f-ring${g.seen?' seen':''}">${avatar(a)}</span><span class="f-stn">${ESC(a.h)}</span></button>`}).join('');
 $('#stories').hidden=!F.groups.length}
$('#stories').addEventListener('click',e=>{const b=e.target.closest('.f-st');if(b)svOpen(+b.dataset.g,F.groups,'#stories')});
$('#pfs').addEventListener('click',e=>{const b=e.target.closest('.f-hl .f-st');if(b)svOpen(+b.dataset.g,PF.hl,'#pfs .f-hl')});
/* the circle a story grows from / shrinks into */
function ringAt(g){const r=$(`${SV.src} .f-st[data-g="${g}"] .f-ring`);if(!r)return null;const b=r.getBoundingClientRect();return b.bottom>0&&b.top<innerHeight?b:null}
const page=g=>$('#svp').children[g];
function svBuild(){$('#svp').innerHTML=SV.list.map(g=>{const a=accOf(g.a);return `<section class="f-sg"><div class="f-bars">${g.items.map(()=>'<span class="f-bar"><i></i></span>').join('')}</div>
<div class="f-sh"><span class="f-sa">${avatar(a)}<span class="f-pn"><span class="f-pnl"><b>${ESC(g.hl?g.t:a.h)}</b>${g.hl?'':`<small>${ESC(g.t)}</small>`}</span><span class="f-sst"></span></span></span><button class="f-sx" aria-label="Close">×</button></div><div class="f-sc"></div></section>`}).join('')}
function svShow(g,i){const G=SV.list[g];if(!G)return svClose();SV.g=g;SV.i=i;SV.el=0;
 [...$('#svp').children].forEach((s,k)=>{if(k!=g)s.querySelector('.f-sc').innerHTML=''});
 const s=page(g);s.querySelectorAll('.f-bar i').forEach((b,k)=>b.style.width=k<i?'100%':'0');
 const it=G.items[i];s.querySelector('.f-sst').innerHTML=subHTML([it.st&&'♪ '+it.st]);subs(s);
 const c=s.querySelector('.f-sc');c.innerHTML='<div class="f-si">'+(it.cd!=null?cdHTML(it,' f-cds'):reviewHTML(it.n,it.o))+'</div>';c.scrollTop=0;imgs(c);mj(c);
 if(!G.seen){G.seen=true;if(!G.hl)A_.seen(G.a)}tune()}
function svTick(t){if(!SV.on)return;const dt=SV.last?t-SV.last:0;SV.last=t;if(!SV.hold)SV.el+=dt;
 const b=page(SV.g)?.querySelectorAll('.f-bar i')[SV.i];if(b)b.style.width=Math.min(100,SV.el/SV.DUR*100)+'%';
 if(SV.el>=SV.DUR)svNext();SV.raf=requestAnimationFrame(svTick)}
/* the pager settles itself (the WebView's own snap was abrupt): an ease-out to an account's page, the cube following */
let GLIDE=0;function glide(g,ms=280){const p=$('#svp'),from=p.scrollLeft,to=g*p.clientWidth;cancelAnimationFrame(GLIDE);if(RM()||Math.abs(to-from)<1){p.scrollLeft=to;return}
 const t0=performance.now();p.style.overflowX='hidden';const step=t=>{const k=Math.min(1,(t-t0)/ms),e=1-Math.pow(1-k,3);p.scrollLeft=from+(to-from)*e;
  if(k<1)GLIDE=requestAnimationFrame(step);else p.style.overflowX=''};GLIDE=requestAnimationFrame(step)}
function svGo(g){glide(g);svShow(g,0)}
function svNext(){const G=SV.list[SV.g];if(SV.i<G.items.length-1)svShow(SV.g,SV.i+1);else if(SV.g<SV.list.length-1)svGo(SV.g+1);else svClose()}
function svPrev(){if(SV.i>0)svShow(SV.g,SV.i-1);else if(SV.g>0)svGo(SV.g-1);else svShow(SV.g,0)}
function svOpen(g,list,src){SV.list=list;SV.src=src;svBuild();const sv=$('#sv'),r=ringAt(g);sv.classList.add('on');SV.on=true;SV.last=0;A_.story(true);
 if(r&&!RM()){sv.style.transformOrigin=`${r.left+r.width/2}px ${r.top+r.height/2}px`;sv.animate([{transform:`scale(${r.width/innerWidth})`,opacity:.3,borderRadius:'50%'},{transform:'none',opacity:1,borderRadius:'0'}],{duration:200,easing:'cubic-bezier(.2,.8,.2,1)'})}
 const p=$('#svp');p.scrollLeft=g*p.clientWidth;cube();svShow(g,0);cancelAnimationFrame(SV.raf);SV.raf=requestAnimationFrame(svTick)}
function svClose(now){if(!SV.on)return;SV.on=false;cancelAnimationFrame(SV.raf);const sv=$('#sv'),r=!now&&!RM()&&ringAt(SV.g),done=()=>{if(F.next){F.groups=F.next;F.next=null}rings();tune()};
 A_.story(false);
 if(r){sv.style.transformOrigin=`${r.left+r.width/2}px ${r.top+r.height/2}px`;sv.animate([{transform:'none',opacity:1,borderRadius:'0'},{transform:`scale(${r.width/innerWidth})`,opacity:0,borderRadius:'50%'}],{duration:170,easing:'cubic-bezier(.4,0,.6,1)'}).onfinish=()=>{if(!SV.on){sv.classList.remove('on');$('#svp').innerHTML=''}};return done()}
 sv.classList.remove('on');$('#svp').innerHTML='';done()}
/* between accounts the stories turn like a cube: each account's page pivots on the edge it shares with the next as the pager scrolls
   (a swipe or the move to the next account), darkening a little as it turns away */
let CUBE=0;function cube(){CUBE=0;const p=$('#svp'),w=p.clientWidth;if(!w)return;
 p.querySelectorAll('.f-sg').forEach(s=>{const f=Math.max(-1,Math.min(1,(s.offsetLeft-p.scrollLeft)/w));
  if(RM()||Math.abs(f)<.001||Math.abs(f)>=1){s.style.transform='';s.style.filter='';return}
  const e=f<0?w/2:-w/2;s.style.transform=`perspective(${w*2.2}px) translateX(${e}px) rotateY(${f*90}deg) translateX(${-e}px)`;s.style.filter=`brightness(${1-Math.abs(f)*.45})`})}
$('#svp').addEventListener('scroll',()=>{if(!CUBE)CUBE=requestAnimationFrame(cube)},{passive:true});
/* a swipe between accounts: on release, on to the next page past a quarter (or a quick flick), otherwise back */
let SW=null;$('#svp').addEventListener('touchstart',e=>{const p=$('#svp');cancelAnimationFrame(GLIDE);p.style.overflowX='';SW={x:e.touches[0].clientX,s:p.scrollLeft,t:performance.now()}},{passive:true});
$('#svp').addEventListener('touchend',()=>{if(!SW||!SV.on)return;const p=$('#svp'),w=p.clientWidth,d=p.scrollLeft-SW.s,v=d/Math.max(1,performance.now()-SW.t);SW=null;
 if(Math.abs(d)<2)return;let g=Math.round(SW_g(p,w,d,v));g=Math.max(0,Math.min(SV.list.length-1,g));glide(g);if(g!=SV.g)svShow(g,0)},{passive:true});
const SW_g=(p,w,d,v)=>{const base=SV.g;return Math.abs(d)>w*.25||Math.abs(v)>.45?base+Math.sign(d):base};
let SVS=0;$('#svp').addEventListener('scroll',()=>{clearTimeout(SVS);SVS=setTimeout(()=>{const p=$('#svp'),g=Math.round(p.scrollLeft/p.clientWidth);if(SV.on&&g!=SV.g)svShow(g,0)},120)},{passive:true});
/* a tap: right 70% = next, left 30% = previous; holding pauses; the account at the top opens its profile */
let PD=null,HT=0;
$('#svp').addEventListener('pointerdown',e=>{if(e.target.closest('.f-sx,.f-sa'))return;PD={x:e.clientX,y:e.clientY,t:Date.now()};HT=setTimeout(()=>{SV.hold=true},180)});
/* the viewer acts on pointerup, and the click that follows would land on whatever is under it once it has closed (a post's account,
   a story ring, a menu): that one click is swallowed */
let EAT=0;document.addEventListener('click',e=>{if(Date.now()-EAT<450&&!e.target.closest('#sv.on')){EAT=0;e.stopPropagation();e.preventDefault()}},true);
$('#svp').addEventListener('pointerup',e=>{EAT=Date.now();clearTimeout(HT);const d=PD;PD=null;const held=SV.hold;SV.hold=false;
 if(e.target.closest('.f-sx'))return svClose();
 if(e.target.closest('.f-sa')){const G=SV.list[SV.g],it=G.items[SV.i];if(G.a<0&&!SPN[G.a])return;svClose(true);
  return openAccount({a:G.a,n:it.n,o:it.o,s:it.s,st:it.st,likes:120+Math.random()*60000|0,coms:4+Math.random()*900|0,cap:'',cm:[],t:G.t&&!G.hl?G.t+' ago':'just now'})}
 if(!d||held||Math.hypot(e.clientX-d.x,e.clientY-d.y)>10)return;
 e.clientX<innerWidth*.3?svPrev():svNext()});
$('#svp').addEventListener('pointercancel',()=>{clearTimeout(HT);PD=null;SV.hold=false});

/* ---- profiles: a page that slides in over the feed. an account's (made by the app: name, id, counts, bio, highlights, its posts with
   the card it was opened from first), daily.heatmap's (a post for every day cards were done) and saved.cards (the archive) */
const PF={on:false,list:[],hl:[],first:null,a:0,more:false,wait:false};
function openAccount(p){if(p.a==-1)return heatProfile();if(SPN[p.a]){PF.first=null;return A_.profile(p.a)}if(p.a<0)return;PF.first=p;A_.profile(p.a)}
function pfRender(j){if(!PF.on){PF.on=true;PFE.classList.add('on');PFE.scrollTop=0;A_.pfOpen(true);void PFE.offsetWidth;PFE.classList.add('in')}else PFE.scrollTop=0;
 PF.a=j.a;PF.list=(PF.first?[PF.first]:[]).concat(j.list);PF.first=null;PF.more=j.a>=0;
 PF.hl=(j.hl||[]).map(h=>({a:j.a,t:h.t,hl:true,ic:h.ic,items:h.items,seen:true}));
 const a=accOf(j.a),st=(n,l)=>n<0?'':`<div><b>${n.toLocaleString()}</b><small>${l}</small></div>`;
 $('#pfs').innerHTML=`<header class="f-top f-pft"><button class="f-back" aria-label="Back">‹</button><b>${ESC(a.h)}</b>${j.a>=0||SPN[j.a]?`<button class="f-pdots" aria-label="More">${SVG(ICN.dots)}</button>`:''}</header>
<section class="f-prof${j.a==-2?' f-saved':''}"><div class="f-pr1">${avatar(a,' f-big')}<div class="f-stats">${st(j.posts,'posts')}${st(j.followers,'followers')}${st(j.following,'following')}</div></div>
${j.a==-2?'':`<div class="f-bio"><b>${ESC(j.name)}</b>${j.bio?`<p>${ESC(j.bio)}</p>`:''}</div>`}
${j.a>=0||SPN[j.a]?(F.fol&&F.fol.has(a.h)?'<button class="nx f-follow on">Following</button>':'<button class="nx f-follow">Follow</button>'):''}
${PF.hl.length?`<div class="f-hl">${PF.hl.map((h,i)=>`<button class="f-st" data-g="${i}"><span class="f-ring seen"><span class="f-av f-hlc">${SVG(h.ic)}</span></span><span class="f-stn">${ESC(h.t)}</span></button>`).join('')}</div>`:''}</section>`;
 const l=$('#pfl');l.innerHTML='';pfAdd(PF.list,0);if(!PF.list.length)l.innerHTML=`<p class="f-none">${j.a==-2?'Saved cards show up here. Tap the bookmark on a post to save it.':'No posts yet.'}</p>`;
 setTimeout(tune,350)}
function pfAdd(l,at){const box=$('#pfl');box.querySelector('.f-loadmore')?.remove();const t=document.createElement('div');
 t.innerHTML=l.map((p,k)=>postHTML(p,'p'+(at+k))).join('')+(PF.more&&l.length?'<div class="f-loadmore"><i class="lg"></i></div>':'');const els=[...t.children];els.forEach(e=>{box.appendChild(e);watch(e)});els.forEach(subs);PF.wait=false}
function pfClose(now){if(!PF.on)return;PF.on=false;A_.pfOpen(false);PFE.classList.remove('in');const done=()=>{if(PF.on)return;PFE.classList.remove('on');$('#pfl').innerHTML='';$('#pfs').innerHTML='';tune()};
 if(now||RM())return done();setTimeout(done,260)}
$('#pfs').addEventListener('click',e=>{const pd=e.target.closest('.f-pdots'),hd=pd&&pd.closest('header');if(!e.target.closest('.f-menu'))menuClose();
 if(pd){if(PD_OPEN!==hd)hd.insertAdjacentHTML('beforeend',`<div class="f-menu"><button class="f-hide f-block">${SVG(ICN.ban)}<span>Block</span></button></div>`);PD_OPEN=null;return}   /* the profile's ⋯ (top right) */
 if(e.target.closest('.f-block'))return blockAcc(PF.a);
 if(e.target.closest('.f-back'))return pfClose();const f=e.target.closest('.f-follow');if(f){const on=f.classList.toggle('on');f.textContent=on?'Following':'Follow';const h=accOf(PF.a).h;F.fol=F.fol||new Set();on?F.fol.add(h):F.fol.delete(h);A_.follow(h,on)}});   /* kept by the app (the Following filter) */
/* whether the profile's menu was open when the finger went down on its dots (a second tap closes it) */
let PD_OPEN=null;document.addEventListener('pointerdown',e=>{const pd=e.target.closest&&e.target.closest('.f-pdots'),hd=pd&&pd.closest('header');PD_OPEN=hd&&hd.querySelector('.f-menu')?hd:null},true);
PFE.addEventListener('scroll',()=>{if(PF.more&&!PF.wait&&PFE.clientHeight+PFE.scrollTop>PFE.scrollHeight-PFE.clientHeight*1.5){PF.wait=true;A_.pmore()}},{passive:true});
/* daily.heatmap's profile: a post for each day cards were done, newest first: that day's count and its month with the day ringed */
function heatProfile(){const days=Object.keys(ACT).filter(k=>+ACT[k]>0).sort().reverse(),tot=days.reduce((s,k)=>s+ +ACT[k],0);
 pfRender({a:-1,name:'Daily Heatmap',bio:`${tot.toLocaleString()} cards on ${days.length} day${days.length==1?'':'s'}`,posts:days.length,followers:-1,following:-1,hl:[],
  list:days.map(k=>({a:-1,day:k,c:+ACT[k],likes:40+Math.random()*4000|0,coms:Math.random()*200|0,cap:`${ACT[k]} card${ACT[k]==1?'':'s'} done #dailygrind`,cm:[],t:new Date(k+'T00:00').toLocaleDateString(undefined,{weekday:'long',day:'numeric',month:'long'})}))})}
function dayHTML(p){const d=new Date(p.day+'T00:00'),y=d.getFullYear(),mo=d.getMonth();
 return `<div class="f-day"><b>${p.c.toLocaleString()}</b><small>card${p.c==1?'':'s'} done</small><div class="f-hm f-dayhm">${monthBlock(ACT,hmMax(ACT),y,mo,new Date(y,mo+1,0).getDate(),p.day)}</div></div>`}

/* ---- the search view (the magnifier right of the logo): slides in over the feed like a profile. the box takes an Anki-style query
   (Search.kt), as you type; the Decks and Tags buttons open a picker of the decks (with their subjects and subdecks) or the tags (split
   at ::), collapsible, each row with a three-way switch: tapped, it picks (on), then leaves out (excluded), then lets go (off). setting a
   row sets everything under it the same; changing a row turns the rows above it off. what's picked shows as chips under the box (the
   topmost picked row of each branch; × lets it go), after the card count (the hits' cards; all cards with nothing searched). the hits are posts, 10 at a time */
const SR={on:false,seq:0,list:[],more:false,wait:false,trees:null,by:null,asked:false,st:{d:new Map(),t:new Map()},open:new Set(),last:null},SRE=$('#sr'),SRL=$('#srl');
const DICN='<rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/>',TICN='<path d="M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z"/><circle cx="7.5" cy="7.5" r=".5" fill="currentColor"/>',XICN='<path d="M18 6 6 18"/><path d="m6 6 12 12"/>';
function srOpen(){if(SR.on)return;SR.on=true;menuClose();SRE.classList.add('on');A_.srOpen(true);void SRE.offsetWidth;SRE.classList.add('in');
 if(!SR.trees&&!SR.asked){SR.asked=true;A_.strees()}if(!SR.last)srHint();chipFade();tune();if(!$('#sq').value)setTimeout(()=>{if(SR.on&&!PK.on)$('#sq').focus()},RM()?0:280)}
function srClose(now){if(!SR.on)return;SR.on=false;pkClose();menuClose();$('#sq').blur();A_.srOpen(false);SRE.classList.remove('in');const done=()=>{if(!SR.on)SRE.classList.remove('on')};
 if(now||RM())done();else setTimeout(done,260);tune()}
function srHint(){SRL.innerHTML='<div class="f-shint"><b>Search your cards</b>Words, "a phrase", <code>-word</code> to leave one out, <code>or</code>, <code>deck:</code> and <code>tag:</code> (<code>-deck:</code>, <code>-tag:</code> to exclude). The buttons in the box pick decks and tags.</div>'}
/* the trees: [{n name, k key, c cards, s kids}]; each node gets its parent (p) and is found by key. the decks come at once, the tags
   once the app has read every card (R.sprog counts that up) */
function srTrees(j){SR.trees=SR.trees||{d:null,t:null};SR.by=SR.by||{d:new Map(),t:new Map()};
 for(const kd of ['d','t']){if(!j[kd])continue;SR.trees[kd]=j[kd];SR.by[kd]=new Map();const walk=(l,par)=>l.forEach(n=>{n.p=par;SR.by[kd].set(n.k,n);walk(n.s||[],n)});walk(SR.trees[kd],null);
  for(const k of [...SR.st[kd].keys()])if(!SR.by[kd].has(k))SR.st[kd].delete(k)}
 if(j.t)SR.prog=100;if(j.c!=null){SR.total=j.c;count()}if(PK.on)pkRender();chips()}
const waitHTML=()=>SR.err?`<p class="f-pkn">Something went wrong: ${ESC(SR.err)}</p>`:`<div class="f-loadmore"><i class="lg"></i></div><p class="f-pkn f-prog">${SR.prog?`Reading your cards… ${SR.prog}%`:'Reading your cards…'}</p>`;
const stOf=(kd,k)=>SR.st[kd].get(k)||0;   /* 0 off, 1 on, 2 excluded */
function setSt(kd,n,v){const m=SR.st[kd],go=x=>{v?m.set(x.k,v):m.delete(x.k);(x.s||[]).forEach(go)};go(n);for(let a=n.p;a;a=a.p)m.delete(a.k)}
/** the topmost picked rows: [node, state] */
function picked(kd){const out=[];if(!SR.trees||!SR.trees[kd])return out;const walk=l=>l.forEach(n=>{const v=stOf(kd,n.k);if(v)out.push([n,v]);else walk(n.s||[])});walk(SR.trees[kd]);return out}
const pathOf=n=>{const l=[];for(let a=n;a;a=a.p)l.unshift(a.n);return l.join(' · ')};
function chips(){const c=$('#schips'),l=[...picked('d').map(x=>['d',...x]),...picked('t').map(x=>['t',...x])];
 c.innerHTML=l.map(([kd,n,v])=>`<span class="f-chip${v==2?' ex':''}" data-kd="${kd}" data-k="${ESC(n.k)}">${SVG(kd=='d'?DICN:TICN)}<span>${v==2?'-':''}${ESC(kd=='d'?pathOf(n):n.n)}</span><button aria-label="Remove">${SVG(XICN)}</button></span>`).join('');
 c.hidden=!l.length;$('#sdk').classList.toggle('on',SR.st.d.size>0);$('#stg').classList.toggle('on',SR.st.t.size>0);chipFade()}
function count(){const v=SR.n===undefined?SR.total:SR.n,e=$('#scnt');e.textContent=v==null?'…':v.toLocaleString();e.setAttribute('aria-label',v==null?'Counting cards':`${v} cards`);chipFade()}
function chipFade(){const c=$('#schips');c.classList.toggle('sl',c.scrollLeft>2);c.classList.toggle('sr',c.scrollLeft+c.clientWidth<c.scrollWidth-2)}
$('#schips').addEventListener('scroll',chipFade,{passive:true});
$('#schips').addEventListener('click',e=>{const b=e.target.closest('.f-chip button');if(!b||!SR.by)return;const ch=b.closest('.f-chip'),kd=ch.dataset.kd,n=SR.by[kd].get(ch.dataset.k);if(!n)return;
 setSt(kd,n,0);chips();if(PK.on)pkMarks();srRun()});
const pickJ=kd=>JSON.stringify(picked(kd).map(([n,v])=>[n.k,v==2]));
function srRun(){const q=$('#sq').value.trim(),d=pickJ('d'),t=pickJ('t'),key=q+'\n'+d+'\n'+t;if(key===SR.last)return;SR.last=key;SR.seq++;SR.list=[];SR.more=false;SR.wait=false;
 SR.n=!q&&d=='[]'&&t=='[]'?undefined:null;count();
 if(SR.n===undefined){srHint();return}
 SR.err=null;SRL.innerHTML=SR.prog==100?'<div class="f-loadmore"><i class="lg"></i></div>':waitHTML();SRL.scrollTop=0;A_.search(q,d,t,SR.seq)}
let SRT=0;$('#sq').addEventListener('input',()=>{clearTimeout(SRT);SRT=setTimeout(srRun,300)});
$('#sq').addEventListener('keydown',e=>{if(e.key=='Enter'){e.preventDefault();clearTimeout(SRT);$('#sq').blur();srRun()}});
SRL.addEventListener('scroll',()=>{if(SR.more&&!SR.wait&&SRL.clientHeight+SRL.scrollTop>SRL.scrollHeight-SRL.clientHeight*1.5){SR.wait=true;A_.smore(SR.seq)}},{passive:true});
SRL.addEventListener('touchstart',()=>{if(document.activeElement===$('#sq'))$('#sq').blur()},{passive:true});   /* scrolling the hits puts the keyboard away */
function srRes(j){if(j.err){SR.err=j.err;if(j.seq===SR.seq){SRL.innerHTML=waitHTML();SR.n='–';count()}if(PK.on)pkRender();return}   /* a failure in the app: said, not a spinner left turning */
 if(j.seq!==SR.seq)return;
 if(!j.add){SR.n=j.c;count();SR.list=[];SRL.innerHTML=j.n?'<div class="f-posts"></div>':'<p class="f-scount">No cards match</p>';SRL.scrollTop=0}
 j.list.forEach(p=>p.sr=true);   /* a search hit: the bookmark up by the dots, no like / comment / share row, no song */
 const box=SRL.querySelector('.f-posts');if(!box)return;box.querySelector('.f-loadmore')?.remove();const at=SR.list.length;SR.list.push(...j.list);SR.more=!!j.more;SR.wait=false;
 const t=document.createElement('div');t.innerHTML=j.list.map((p,k)=>postHTML(p,'s'+(at+k))).join('')+(SR.more?'<div class="f-loadmore"><i class="lg"></i></div>':'');
 const els=[...t.children];els.forEach(e=>{box.appendChild(e);watch(e)});els.forEach(subs)}
/* the Decks / Tags picker */
const PK={on:false,kd:'d'};
const CHV='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg>';   /* Ic.RIGHT (Lucide chevron-right) */
function pkOpen(kd){PK.kd=kd;PK.on=true;$('#sq').blur();$('#spkt').textContent=kd=='d'?'Decks':'Tags';$('#spk').classList.add('on');
 if(!SR.trees&&!SR.asked){SR.asked=true;A_.strees()}pkRender();$('#spkl').scrollTop=0}
function pkClose(){if(!PK.on)return;PK.on=false;$('#spk').classList.remove('on')}
function pkRender(){const l=$('#spkl'),kd=PK.kd;if(!SR.trees||!SR.trees[kd]){l.innerHTML=waitHTML();return}
 const top=SR.trees[kd];if(!top.length){l.innerHTML=`<p class="f-pkn">${kd=='d'?'No decks yet.':'None of your cards have tags.'}</p>`;return}
 const rows=[],walk=(ns,d)=>ns.forEach(n=>{const kids=n.s&&n.s.length,o=SR.open.has(kd+'\n'+n.k);
  rows.push(`<div class="f-pkr" style="--d:${d}" data-k="${ESC(n.k)}"><button class="f-pkc${kids?'':' e'}${o?' o':''}" aria-label="Open">${CHV}</button><button class="f-pkn2"><span>${ESC(n.n)}</span><span class="f-tri" data-s="${stOf(kd,n.k)}" role="switch"><i></i></span></button></div>`);
  if(kids&&o)walk(n.s,d+1)});
 walk(top,0);const st=l.scrollTop;l.innerHTML=rows.join('');l.scrollTop=st}
function pkMarks(){$('#spkl').querySelectorAll('.f-pkr').forEach(r=>{r.querySelector('.f-tri').dataset.s=stOf(PK.kd,r.dataset.k)})}   /* the switches follow without redrawing (so they slide) */
$('#spkl').addEventListener('click',e=>{const r=e.target.closest('.f-pkr');if(!r||!SR.by)return;const kd=PK.kd,n=SR.by[kd].get(r.dataset.k);if(!n)return;const kids=n.s&&n.s.length;
 if(e.target.closest('.f-tri')||!kids&&e.target.closest('.f-pkn2')){setSt(kd,n,(stOf(kd,n.k)+1)%3);pkMarks();chips();srRun();return}   /* a row without subdecks: its name works the switch too */
 if(!kids)return;const id=kd+'\n'+n.k;SR.open.has(id)?SR.open.delete(id):SR.open.add(id);pkRender()});
$('#spkx').onclick=pkClose;$('#spk').addEventListener('click',e=>{if(e.target.id=='spk')pkClose()});
$('#srch').onclick=srOpen;$('#srback').onclick=()=>srClose();$('#srgear').onclick=()=>A_.settings();$('#srwm').onclick=()=>A_.credits();$('#sdk').onclick=()=>pkOpen('d');$('#stg').onclick=()=>pkOpen('t');
function srReset(){srClose(true);SR.trees=null;SR.by=null;SR.asked=false;SR.st={d:new Map(),t:new Map()};SR.open.clear();SR.last=null;SR.prog=0;SR.err=null;SR.list=[];SR.seq++;SR.n=SR.total=undefined;$('#sq').value='';count();chips();srHint()}   /* a new deck (or filter): the search starts over */

/* ---- the app's calls */
/* a note added, changed or removed: the posts showing its card are drawn again, a carousel where it was */
function renote(m){const was=NOTES;NOTES=m;document.querySelectorAll('.f-post').forEach(el=>{const p=postOf(el),b=el.querySelector('.f-pb');
 if(!p||!p.n||!b||b.classList.contains('f-load')||!slides(p).some(c=>was[c.n[0]]!==m[c.n[0]]))return;
 const x=b.querySelector('.f-car')?.scrollLeft||0;b.innerHTML=bodyHTML(p);settle(el);const c=b.querySelector('.f-car');if(c)c.scrollLeft=x})}
const R={
 notes(m){renote(m)},
 theme(t,dark){document.documentElement.dataset.theme=t;document.body.classList.toggle('night_mode',dark);document.body.classList.toggle('nightMode',dark);
  document.body.style.setProperty('--bgc',getComputedStyle(document.body).backgroundColor)},
 feed(d){DATA.paths=d.paths;SET.source=!!d.source;SET.expl=d.expl!==false;SET.tags=!!d.tags;F.acc=d.acc;F.posts=[];F.groups=d.groups;F.saved=new Set(d.saved||[]);F.hp.cm=d.hcm||[];F.fol=new Set(d.fol||[]);$('#posts').innerHTML='';svClose(true);pfClose(true);srReset();rings();
  $('#empty').hidden=!!d.acc.length;HJ='';heat(d.act);addPosts(d.posts);FD.scrollTop=0},
 heat(m){heat(m)},
 refreshed(l){setTimeout(()=>{$('#posts').querySelectorAll('.f-post:not([data-i="h"]),.f-loadmore').forEach(e=>e.remove());F.posts=[];F.wait=false;addPosts(l);
  $('#ptr').classList.remove('spin');ptrSet(0,true);PTR.busy=false},F.nofake?0:Math.max(0,600+Math.random()*900-(Date.now()-PTR.t)))},   /* a believable wait, then the new posts */
 insets(t,b){const s=document.documentElement.style;s.setProperty('--st',t+'px');s.setProperty('--sb',b+'px')},   /* status / navigation bar heights: the page runs behind the status bar */
 posts(l){setTimeout(()=>addPosts(l),Math.max(0,500+Math.random()*900-(Date.now()-(F.asked||0))))},
 stories(g){if(SV.on){F.next=g;return}F.groups=g;rings()},   /* new stories wait while the viewer is open */
 profile(j){pfRender(j)},
 sres(j){srRes(j)},strees(j){srTrees(j)},sprog(p){if(SR.prog==100)return;SR.prog=p;document.querySelectorAll('.f-prog').forEach(e=>e.textContent=`Reading your cards… ${p}%`)},srBack(){PK.on?pkClose():srClose()},srBlur(){$('#sq').blur()},   /* the search view */
 openAccount(ai,p){svClose(true);PF.first=p;A_.profile(ai)},   /* from Reels: that card's account, the card first */
 pposts(l){if(!l.length)PF.more=false;const at=PF.list.length;PF.list.push(...l);setTimeout(()=>pfAdd(l,at),400+Math.random()*700)},
 closeProfile(){pfClose()},
 /* from Reels: the profile page at once (no slide): its name, back and a spinner; R.profile fills it in */
 pfShell(a){svClose(true);const ac=accOf(a);if(!ac)return;PFE.style.transition='none';PF.on=true;PF.a=a;PF.list=[];PF.hl=[];PF.more=false;PFE.classList.add('on','in');void PFE.offsetWidth;PFE.style.transition='';PFE.scrollTop=0;A_.pfOpen(true);
  $('#pfs').innerHTML=`<header class="f-top f-pft"><button class="f-back" aria-label="Back">‹</button><b>${ESC(ac.h)}</b></header>`;$('#pfl').innerHTML='<div class="f-loadmore"><i class="lg"></i></div>'},
 /* the app tour: where these controls are (CSS px, only ones fully on screen), and the feed held still while it shows */
 rects(m){const o={};for(const k in m){const e=document.querySelector(m[k]);if(!e)continue;const r=e.getBoundingClientRect();if(r.width&&r.top>=0&&r.bottom<=innerHeight)o[k]=[r.left,r.top,r.width,r.height]}A_.rects(JSON.stringify(o))},
 tourLock(v){FD.style.overflowY=v?'hidden':''},
 /* the hidden subjects changed (Block): posts and stories from them go */
 blocked(names){const hs=new Set(names),hit=n=>n&&hs.has(subj(n));dropPosts(q=>SPN[q.a]?hs.has(SPN[q.a]):slides(q).some(c=>hit(c.n)));
  const keep=l=>l.filter(g=>!(SPN[g.a]&&hs.has(SPN[g.a]))&&(g.items=g.items.filter(it=>!hit(it.n))).length);F.groups=keep(F.groups);if(F.next)F.next=keep(F.next);if(!SV.on)rings()},
 savedSet(l){F.saved=new Set(l);document.querySelectorAll('.f-post').forEach(x=>{const q=postOf(x),b=x.querySelector('.f-sv');if(q&&q.n&&b)b.classList.toggle('on',F.saved.has(q.n[0]+':'+q.o))})},   /* saved from Reels */
 opts(source,expl,tags){SET.source=!!source;SET.expl=expl!==false;SET.tags=!!tags},   /* Settings › Reviewing (cards drawn from now on) */
 fake(v){F.nofake=!v},   /* Settings › Appearance › Loading animations */
 nocom(v){document.body.classList.toggle('nocom',!!v)},
 srnoprof(v){document.body.classList.toggle('sr-noprof',!!v);subs(SRL)},   /* Settings › Appearance › Hide Profiles in Search View: a hit's deck path in place of its account */
 avatars(solid){document.body.classList.toggle('av-solid',!!solid)},   /* Settings › Appearance › Profile style: plain avatars, no waves */   /* Settings › Appearance › Hide comments */
 close(){svClose()},
 replay(){SONG=null;tune()},   /* the feed is back on screen: its song again */
 /* the songs that are on changed (a genre or playlist switched, a playlist edited): a post's or story's song that's no longer on is
    swapped for one that is (the same one each time for the same song), and the line under the account name follows */
 songsOn(keys){const on=new Set(keys),swap=s=>{if(!s||on.has(s)||!keys.length)return s;let h=0;for(const c of String(s))h=h*31+c.charCodeAt(0)|0;return keys[Math.abs(h)%keys.length]};
  const fix=x=>{if(x&&x.s&&!on.has(x.s)){x.s=x.st=swap(x.s)}};
  F.posts.forEach(fix);PF.list.forEach(fix);F.groups.forEach(g=>g.items.forEach(fix));PF.hl.forEach(g=>g.items.forEach(fix));if(F.next)F.next.forEach(g=>g.items.forEach(fix));
  document.querySelectorAll('.f-post').forEach(el=>{const p=postOf(el),n=el.querySelector('.f-ph .f-pn');if(!p||!p.n||!n)return;n.querySelector('.f-sub')?.remove();n.insertAdjacentHTML('beforeend',subHTML([p.st&&'♪ '+p.st,dir(p.n)]))});
  subs(document);if(SV.on)svShow(SV.g,SV.i);else{SONG=null;tune()}},
 top(i){if(SV.on&&i)svClose(true);if(PF.on)pfClose(!!i);if(SR.on)srClose(!!i);FD.scrollTo({top:0,behavior:i?'instant':'smooth'})}};
