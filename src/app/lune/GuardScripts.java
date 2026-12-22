package app.lune;

/** Privacy scripts that run before the page (from neonbrowse, enabled by the shield). */
final class GuardScripts {
    private GuardScripts() {
    }

    /** Reports sent behind the page's back: sendBeacon answers "sent" without sending, and links lose their ping. */
    static final String PING_JS = """
(function(){
if(window.__luneping)return;window.__luneping=1;
try{Navigator.prototype.sendBeacon=function(){return true;};}catch(e){}
function strip(e){try{var a=e.target&&e.target.closest&&e.target.closest('a[ping]');if(a)a.removeAttribute('ping');}catch(x){}}
['click','auxclick'].forEach(function(t){window.addEventListener(t,strip,true);});
})();
""";

    /** The page asks for the motion events and never gets any; the sensor classes don't exist. */
    static final String SENSOR_JS = """
(function(){
if(window.__lunesens)return;window.__lunesens=1;
var no={devicemotion:1,deviceorientation:1,deviceorientationabsolute:1};
Object.keys(no).forEach(function(t){
  window.addEventListener(t,function(e){e.stopImmediatePropagation();},true);
  try{Object.defineProperty(window,'on'+t,{get:function(){return null;},set:function(){},configurable:true});}catch(e){}
});
['Accelerometer','LinearAccelerationSensor','GravitySensor','Gyroscope','Magnetometer','AbsoluteOrientationSensor','RelativeOrientationSensor','AmbientLightSensor'].forEach(function(k){try{delete window[k];}catch(e){}});
})();
""";

    /** window.name survives page changes: a site could leave an identifier there for the next one. */
    static final String NAME_JS = """
(function(){
if(window.top!==window||!location.hostname)return;
try{if(document.referrer&&new URL(document.referrer).hostname!==location.hostname&&window.name)window.name='';}catch(e){}
})();
""";

    static final String REFERRER_JS = """
(function(){
if(window.__neonRef||!location.hostname)return;
Object.defineProperty(window,'__neonRef',{value:true});
function owner(h){
if(/^[\\d.]+$|:/.test(h))return h;
var p=h.split('.'),n=p.length;
return p.slice(n>2&&/^(com?|net|org|gov|edu|ac)$/.test(p[n-2])?-3:-2).join('.');
}
var here=owner(location.hostname);
if(window.top===window){
try{
if(document.referrer&&owner(new URL(document.referrer).hostname)!==here){
var d=Object.getOwnPropertyDescriptor(Document.prototype,'referrer'),own=document;
d.get=new Proxy(d.get,{apply:function(t,s,a){var v=Reflect.apply(t,s,a);return s===own?'':v;}});
Object.defineProperty(Document.prototype,'referrer',d);
}
}catch(e){}
}
// Files stay as they are: many image servers only serve those coming from the site itself.
var file=/\\.(jpe?g|png|gif|webp|avif|svg|mp4|webm|mkv|mov|m3u8|mp3|m4a|ogg|flac|zip|rar|7z|pdf|apk)$/i;
function link(e){
var n=e.composedPath&&e.composedPath()[0],a=null;
while(n&&!a){if(n.closest)a=n.closest('a[href],area[href]');n=a?null:n.getRootNode&&n.getRootNode().host;if(!n)break;}
if(!a||typeof a.href!=='string')return;
try{
var u=new URL(a.href);
if(/^https?:$/.test(u.protocol)&&owner(u.hostname)!==here&&!file.test(u.pathname))a.referrerPolicy='no-referrer';
}catch(x){}
}
window.addEventListener('click',link,true);
window.addEventListener('auxclick',link,true);
})();
""";

    static final String MORE_JS = """
(function(){
if(window.__neonFp2)return;
Object.defineProperty(window,'__neonFp2',{value:true});
var seed=__SEED__|0,host=location.hostname;
for(var i=0;i<host.length;i++)seed=Math.imul(seed^host.charCodeAt(i),16777619);
seed>>>=0;
// Up to 0.015% either way: doesn't change what you see, but changes the sum.
var fx=1+((seed%2001)/1000-1)*0.00015,fy=1+(((seed>>>11)%2001)/1000-1)*0.00015;
function getter(o,k,f){try{var d=o&&Object.getOwnPropertyDescriptor(o,k);if(d&&d.get){d.get=new Proxy(d.get,{apply:function(t,s,a){return f(Reflect.apply(t,s,a));}});Object.defineProperty(o,k,d);}}catch(e){}}
function method(o,k,f){try{var d=o&&Object.getOwnPropertyDescriptor(o,k);if(d&&typeof d.value==='function'){d.value=new Proxy(d.value,{apply:f});Object.defineProperty(o,k,d);}}catch(e){}}
function proto(k){return window[k]&&window[k].prototype;}
var T=proto('TextMetrics');
['width','actualBoundingBoxLeft','actualBoundingBoxRight'].forEach(function(k){getter(T,k,function(v){return v*fx;});});
['fontBoundingBoxAscent','fontBoundingBoxDescent','actualBoundingBoxAscent','actualBoundingBoxDescent','emHeightAscent','emHeightDescent'].forEach(function(k){getter(T,k,function(v){return v*fy;});});
function nudge(r){try{r.width*=fx;r.height*=fy;}catch(e){}return r;}
function rects(t,s,a){var l=Reflect.apply(t,s,a);for(var i=0;i<l.length;i++)nudge(l[i]);return l;}
// Element getBoundingClientRect is left out: sites build the layout with it.
method(proto('Element'),'getClientRects',rects);
method(proto('Range'),'getClientRects',rects);
method(proto('Range'),'getBoundingClientRect',function(t,s,a){return nudge(Reflect.apply(t,s,a));});
var N=proto('NetworkInformation'),net={type:'wifi',effectiveType:'4g',rtt:50,downlink:10,downlinkMax:Infinity};
Object.keys(net).forEach(function(k){getter(N,k,function(){return net[k];});});
method(proto('SpeechSynthesis'),'getVoices',function(){return [];});
var V=Navigator.prototype;
try{delete V.gpu;}catch(e){}
method(V,'getGamepads',function(){return [null,null,null,null];});
method(V,'getInstalledRelatedApps',function(){return Promise.resolve([]);});
method(proto('Performance'),'now',function(t,s,a){return Math.floor(Reflect.apply(t,s,a));});
})();
""";

    static final String CONSENT_JS = """
(function(){
if(window.top!==window||window.__nbConsent)return;window.__nbConsent=1;
var SEL=['#onetrust-consent-sdk','#onetrust-banner-sdk','#onetrust-pc-sdk','.onetrust-pc-dark-filter','#CybotCookiebotDialog','#CybotCookiebotDialogBodyUnderlay',
'.qc-cmp2-container','#qc-cmp2-container','#didomi-host','.didomi-popup-backdrop','#didomi-popup','#usercentrics-root','#cookie-law-info-bar','#cookie-notice','#cookieconsent',
'.cc-window','.cc-banner','#cmpbox','#cmpbox2','.cmp-root','[id^=sp_message_container]','.truste_overlay','#truste-consent-track','#CookieBanner','#cookie-banner','#cookie-consent',
'#cookiebanner','.cookie-banner','.cookie-consent','.cookie-notice','.cookies-banner','#gdpr-cookie-notice','.gdpr-banner','#gdpr-consent','.fc-consent-root','#hs-eu-cookie-confirmation','.osano-cm-window','.osano-cm-dialog','#iubenda-cs-banner','.iubenda-cs-container','#cookiescript_injected','#termly-code-snippet-support','.klaro','#axeptio_overlay'];
var BTN=['#onetrust-reject-all-handler','.ot-pc-refuse-all-handler','#onetrust-accept-btn-handler','#CybotCookiebotDialogBodyButtonDecline',
'#didomi-notice-disagree-button','.didomi-continue-without-agreeing','.qc-cmp2-summary-buttons button[mode=secondary]','.iubenda-cs-reject-btn','.osano-cm-denyAll','.cc-deny','.fc-cta-do-not-consent'];
var RX=/^(reject all|reject|decline|deny|refuse|only necessary|necessary only|only essential|continue without accepting|rejeitar tudo|rejeitar|recusar|negar|apenas necess[aá]rios|apenas essenciais|refuser|tout refuser|alle ablehnen|ablehnen|rechazar|rifiuta)/i;
var ALL=SEL.join(','),st=document.createElement('style');st.textContent=ALL+'{display:none!important}';
var hit=false,n=0,iv,lastSeen=null;
function put(){var r=document.head||document.documentElement;if(r&&!st.parentNode)r.appendChild(st);}
function seen(){try{if(lastSeen&&lastSeen.isConnected&&lastSeen.matches(ALL))return true;lastSeen=document.querySelector(ALL);if(lastSeen)return true;}catch(x){}lastSeen=null;return false;}
function click(){
for(var i=0;i<BTN.length;i++){try{var b=document.querySelector(BTN[i]);if(b){b.click();return;}}catch(x){}}
var roots=document.querySelectorAll('[id*=cookie i],[class*=cookie i],[id*=consent i],[class*=consent i],[id*=gdpr i],[class*=gdpr i]');
for(var j=0;j<roots.length&&j<12;j++){var r=roots[j];if(r.tagName==='BODY'||r.tagName==='HTML')continue;
var bs=r.querySelectorAll('button,a[role=button],[role=button]');for(var k=0;k<bs.length&&k<30;k++){var t=(bs[k].innerText||'').trim();if(t.length<30&&RX.test(t)){bs[k].click();return;}}}}
function unlock(){var b=document.body,h=document.documentElement;if(!b)return;
[b,h].forEach(function(e){var c=getComputedStyle(e);if(c.overflow==='hidden'||c.overflowY==='hidden'){e.style.setProperty('overflow','auto','important');}
if(e===b&&c.position==='fixed'){e.style.setProperty('position','static','important');}});
var nc=b.className.replace(/\\b(modal-open|no-scroll|noscroll|overflow-hidden|ot-sdk-show-settings|didomi-popup-open|sp-message-open|cookie-modal-open)\\b/g,'');if(nc!==b.className)b.className=nc;}
function tick(){
if(!document.hidden){
 put();
 if(seen()){hit=true;try{click();}catch(x){}unlock();}
 if(hit)unlock();
}
n++;
if((hit&&n<8)||(!hit&&n<18))iv=setTimeout(tick,hit?500:Math.min(2500,400+n*160));
}
put();iv=setTimeout(tick,400);
document.addEventListener('DOMContentLoaded',tick);
})();
""";

    static final String WEBRTC_JS = """
(function(){
var N=window.RTCPeerConnection;
if(!N||window.__neonRtc)return;
Object.defineProperty(window,'__neonRtc',{value:true});
var free=false,open=[],set=N.prototype.setConfiguration;
function tight(c){return Object.assign({},c,{iceTransportPolicy:'relay'});}
function keep(pc,c){
open=open.filter(function(o){var p=o[0].deref();return p&&p!==pc&&p.signalingState!=='closed';});
open.push([new WeakRef(pc),c||{}]);
}
var P=new Proxy(N,{construct:function(t,a,n){
var target=n===P?t:n;
if(free)return Reflect.construct(t,a,target);
var pc=Reflect.construct(t,[tight(a[0])].concat(Array.prototype.slice.call(a,1)),target);
keep(pc,a[0]);return pc;}});
N.prototype.constructor=P;
N.prototype.setConfiguration=function(c){if(free)return set.apply(this,arguments);var r=set.call(this,tight(c));keep(this,c);return r;};
window.RTCPeerConnection=P;
if(window.webkitRTCPeerConnection)window.webkitRTCPeerConnection=P;
var M=window.MediaDevices&&MediaDevices.prototype,ask=M&&M.getUserMedia;
if(ask)M.getUserMedia=function(){return ask.apply(this,arguments).then(function(s){
if(!free){free=true;open.forEach(function(o){var pc=o[0].deref();if(!pc||pc.signalingState==='closed')return;
try{set.call(pc,o[1]);if(pc.localDescription)pc.restartIce();}catch(e){}});open=[];}
return s;});};
})();
""";

    static final String LAN_JS = """
(function(){
var W=window.WebSocket;
if(!W||window.__neonLan)return;
Object.defineProperty(window,'__neonLan',{value:true});
var lan=/^(localhost|.+\\.(localhost|local|lan|home\\.arpa)|(0|10|127)(\\.\\d+){3}|192\\.168(\\.\\d+){2}|172\\.(1[6-9]|2\\d|3[01])(\\.\\d+){2}|169\\.254(\\.\\d+){2}|\\[(::1?|::ffff:.*|fe[89ab].*|f[cd].*)\\])$/i;
var host=location.hostname;
if(!host||lan.test(host)||host.indexOf('.')<0)return;
var P=new Proxy(W,{construct:function(t,a,n){
var h='';try{h=new URL(a[0],location.href).hostname;}catch(e){}
if(lan.test(h))throw new DOMException('Blocked','SecurityError');
return Reflect.construct(t,a,n===P?t:n);}});
W.prototype.constructor=P;
window.WebSocket=P;
})();
""";

    static final String FINGERPRINT_JS = """
(function(){
if(window.__neonFp)return;
Object.defineProperty(window,'__neonFp',{value:true});
var seed=__SEED__|0,host=location.hostname;
for(var i=0;i<host.length;i++)seed=Math.imul(seed^host.charCodeAt(i),16777619);
seed>>>=0;
function wrap(o,k,f){try{var d=Object.getOwnPropertyDescriptor(o,k);if(d&&typeof d.value==='function'){d.value=new Proxy(d.value,{apply:f});Object.defineProperty(o,k,d);}}catch(e){}}
function value(k,v){try{var o=Navigator.prototype,d=Object.getOwnPropertyDescriptor(o,k);if(d&&d.get){d.get=new Proxy(d.get,{apply:function(t,s){Reflect.apply(t,s,[]);return v;}});Object.defineProperty(o,k,d);}}catch(e){}}
value('hardwareConcurrency',8);
value('deviceMemory',4);
try{delete Navigator.prototype.getBattery;}catch(e){}
// Only opaque pixels: touching transparent ones would stain the image.
function noise(d){
var r=seed||1,n=d.length>>2;
for(var p=r%61;p<n;p+=1+r%61){
r^=r<<13;r^=r>>>17;r^=r<<5;r>>>=0;
var q=p*4;if(d[q+3]===255)d[q+r%3]^=1;
}
}
var C=window.CanvasRenderingContext2D&&CanvasRenderingContext2D.prototype,O=window.OffscreenCanvasRenderingContext2D&&OffscreenCanvasRenderingContext2D.prototype;
var read=C&&C.getImageData,put=C&&C.putImageData,draw=C&&C.drawImage,ctx=window.HTMLCanvasElement&&HTMLCanvasElement.prototype.getContext;
function pixels(t,s,a){var m=Reflect.apply(t,s,a);try{if(m.data instanceof Uint8ClampedArray)noise(m.data);}catch(e){}return m;}
if(C)wrap(C,'getImageData',pixels);
if(O)wrap(O,'getImageData',pixels);
function copy(c){
try{
if(!c.width||!c.height||c.width*c.height>4e6)return c;
var n=document.createElement('canvas');n.width=c.width;n.height=c.height;
var x=ctx.call(n,'2d');draw.call(x,c,0,0);
var m=read.call(x,0,0,n.width,n.height);noise(m.data);put.call(x,m,0,0);return n;
}catch(e){return c;}
}
function output(t,s,a){return Reflect.apply(t,s instanceof HTMLCanvasElement?copy(s):s,a);}
if(C){wrap(HTMLCanvasElement.prototype,'toDataURL',output);wrap(HTMLCanvasElement.prototype,'toBlob',output);}
[window.WebGLRenderingContext,window.WebGL2RenderingContext].forEach(function(G){
if(G)wrap(G.prototype,'getParameter',function(t,s,a){var v=Reflect.apply(t,s,a);return v&&a[0]===37445?'Qualcomm':v&&a[0]===37446?'Adreno (TM) 650':v;});
});
var A=window.AudioBuffer&&AudioBuffer.prototype,done=new WeakMap();
if(A){
var get=A.getChannelData;
function sound(b,c){
var d=get.call(b,c),s=done.get(b);
if(!s)done.set(b,s=new Set());
if(!s.has(c)){s.add(c);for(var i=seed%97;i<d.length;i+=97)if(d[i])d[i]+=((seed>>>(i%24))%9-4)*1e-7;}
return d;
}
wrap(A,'getChannelData',function(t,s,a){try{return sound(s,a[0]);}catch(e){return Reflect.apply(t,s,a);}});
wrap(A,'copyFromChannel',function(t,s,a){try{sound(s,a[1]);}catch(e){}return Reflect.apply(t,s,a);});
}
})();
""";

    /** Swaps the timezone the page sees. Date stores only an instant; here it changes how it becomes date and time, and the way back. */
    static final String ZONE_JS = """
(function(){
if(window.__neonTz)return;
Object.defineProperty(window,'__neonTz',{value:true});
var zone='__ZONE__',D=Date,P=D.prototype,I=Intl.DateTimeFormat,n={},cache=new Map();
Object.getOwnPropertyNames(P).forEach(function(k){if(typeof P[k]==='function')n[k]=P[k];});
function call(k,d,a){return Reflect.apply(n[k],d,a||[]);}
var parts=new I('en-US',{timeZone:zone,hourCycle:'h23',year:'numeric',month:'numeric',day:'numeric',hour:'numeric',minute:'numeric',second:'numeric',era:'short'});
var split=I.prototype.formatToParts;
// How much to add to universal time to get the timezone's, in milliseconds.
function offset(t){
var slot=Math.floor(t/9e5),o=cache.get(slot);
if(o!==undefined)return o;
var base=slot*9e5,v={};
try{split.call(parts,new D(base)).forEach(function(p){v[p.type]=p.value;});}catch(e){return 0;}
var u=new D(0),y=+v.year;
call('setUTCFullYear',u,[/^B/.test(v.era)?1-y:y,v.month-1,+v.day]);
call('setUTCHours',u,[+v.hour,+v.minute,+v.second,0]);
o=call('getTime',u)-base;
if(cache.size>5000)cache.clear();
cache.set(slot,o);
return o;
}
function toUtc(local){if(local!==local)return local;var t=local-offset(local);return local-offset(t);}
function shifted(d){var t=call('getTime',d);return t!==t?null:new D(t+offset(t));}
function patch(o,k,f){var d=Object.getOwnPropertyDescriptor(o,k);if(!d||typeof d.value!=='function')return;d.value=new Proxy(d.value,{apply:f});Object.defineProperty(o,k,d);}
['FullYear','Month','Date','Day','Hours','Minutes','Seconds','Milliseconds'].forEach(function(k){
patch(P,'get'+k,function(t,s){var d=shifted(s);return d?call('getUTC'+k,d):NaN;});
if(k!=='Day')patch(P,'set'+k,function(t,s,a){
var d=shifted(s);
if(!d){if(k!=='FullYear')return NaN;d=new D(0);}
call('setUTC'+k,d,a);
return call('setTime',s,[toUtc(call('getTime',d))]);
});
});
patch(P,'getYear',function(t,s){var d=shifted(s);return d?call('getUTCFullYear',d)-1900:NaN;});
patch(P,'getTimezoneOffset',function(t,s){var v=call('getTime',s);return v!==v?NaN:-offset(v)/6e4;});
var days=['Sun','Mon','Tue','Wed','Thu','Fri','Sat'],months=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
function two(v){return String(v).padStart(2,'0');}
var long=new I(undefined,{timeZone:zone,timeZoneName:'long'});
function date(d){var y=call('getUTCFullYear',d);return days[call('getUTCDay',d)]+' '+months[call('getUTCMonth',d)]+' '+two(call('getUTCDate',d))+' '+(y<0?'-':'')+String(Math.abs(y)).padStart(y<0?6:4,'0');}
function time(d,t){
var o=Math.trunc(offset(t)/6e4),m=Math.abs(o),name='';
split.call(long,new D(t)).forEach(function(p){if(p.type==='timeZoneName')name=p.value;});
return two(call('getUTCHours',d))+':'+two(call('getUTCMinutes',d))+':'+two(call('getUTCSeconds',d))+' GMT'+(o<0?'-':'+')+two(Math.floor(m/60))+two(m%60)+' ('+name+')';
}
function text(s,withDate,withTime){var d=shifted(s),t=call('getTime',s);return d?(withDate?date(d):'')+(withDate&&withTime?' ':'')+(withTime?time(d,t):''):'Invalid Date';}
patch(P,'toString',function(t,s){return text(s,true,true);});
patch(P,'toDateString',function(t,s){return text(s,true,false);});
patch(P,'toTimeString',function(t,s){return text(s,false,true);});
function zoned(a){
a=Array.prototype.slice.call(a);
if(a[1]===undefined)a[1]={timeZone:zone};
else if(a[1]!==null&&Object(a[1]).timeZone===undefined){
var o={};
for(var k in Object(a[1]))o[k]=a[1][k];
o.timeZone=zone;a[1]=o;
}
return a;
}
['toLocaleString','toLocaleDateString','toLocaleTimeString'].forEach(function(k){patch(P,k,function(t,s,a){return Reflect.apply(t,s,zoned(a));});});
// Only text with a timezone, or the ISO date alone, is already a definite instant; the rest is local time.
var iso=/^\\s*[+-]?\\d{4,6}(-\\d\\d(-\\d\\d)?)?\\s*$/,fixed=/\\d\\s*z\\s*$|\\b(gmt|utc|ut|[ecmp][sd]t)\\b|:\\d\\d(\\.\\d+)?\\s*[+-]\\d\\d:?\\d\\d/i;
function native(d){
var u=new D(0);
call('setUTCFullYear',u,[call('getFullYear',d),call('getMonth',d),call('getDate',d)]);
call('setUTCHours',u,[call('getHours',d),call('getMinutes',d),call('getSeconds',d),call('getMilliseconds',d)]);
return toUtc(call('getTime',u));
}
var parse=D.parse;
function read(s){var t=parse(s);return t!==t||iso.test(s)||fixed.test(s)?t:native(new D(t));}
patch(D,'parse',function(t,s,a){return read(String(a[0]));});
var Z=new Proxy(D,{
construct:function(t,a,target){
if(target===Z)target=t;
if(a.length>1)a=[toUtc(Reflect.apply(D.UTC,D,a))];
else if(a.length===1&&!(a[0] instanceof D)){
var v=a[0];
if(v!==null&&typeof v==='object'){
var f=v[Symbol.toPrimitive];
v=typeof f==='function'?f.call(v,'default'):typeof v.valueOf()!=='object'?v.valueOf():v.toString();
}
a=[typeof v==='string'?read(v):v];
}
return Reflect.construct(t,a,target);
},
apply:function(){return text(new D(),true,true);}
});
Object.defineProperty(P,'constructor',{value:Z,writable:true,configurable:true});
window.Date=Z;
var F=new Proxy(I,{
construct:function(t,a,target){return Reflect.construct(t,zoned(a),target===F?t:target);},
apply:function(t,s,a){return Reflect.apply(t,s,zoned(a));}
});
Object.defineProperty(I.prototype,'constructor',{value:F,writable:true,configurable:true});
Object.defineProperty(Intl,'DateTimeFormat',{value:F,writable:true,configurable:true});
if(window.Temporal&&Temporal.Now){
patch(Temporal.Now,'timeZoneId',function(){return zone;});
['plainDateTimeISO','plainDateISO','plainTimeISO','zonedDateTimeISO'].forEach(function(k){patch(Temporal.Now,k,function(t,s,a){return Reflect.apply(t,s,[a[0]===undefined?zone:a[0]]);});});
}
})();
""";
}
