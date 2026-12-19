package com.thothuquy.app

/** Các đoạn JavaScript chèn vào trang web. */
object Scripts {

    /**
     * window.webkit.messageHandlers.X.postMessage(...) giống iPhone: gọi qua cầu nối Bunny.post và trả về Promise.
     * Lệnh "hub" chỉ gửi đi, không chờ trả lời.
     */
    const val SHIM = """
(function(){
  if(window.__android)return; window.__android=true;
  var pend={},seq=0;
  function mk(name){return{postMessage:function(msg){
    return new Promise(function(res,rej){
      var id=++seq; pend[id]={res:res,rej:rej};
      try{ Bunny.post(name,id,JSON.stringify(msg)); }catch(e){ delete pend[id]; rej(e); }
    });}};}
  var h={hub:{postMessage:function(m){try{Bunny.post('hub',0,JSON.stringify(m))}catch(e){}}}};
  if(%NATIVE%) h.native=mk('native');
  if(%NEKO%) h.neko=mk('neko');
  window.webkit={messageHandlers:h};
  window.__reply=function(id,ok,payload){var p=pend[id]; if(!p)return; delete pend[id]; if(ok)p.res(payload); else p.rej(new Error(String(payload)));};
})();
"""

    /** Báo cho app lớn biết thanh menu dưới nằm ở đâu và ngón tay đang chạm vào đâu (giống bản iPhone). */
    const val HUB = """
(function(){
  if(window.__hub)return; window.__hub=1;
  var post=function(o){try{window.webkit.messageHandlers.hub.postMessage(o)}catch(e){}};
  var last=-2;
  function navTop(){
    var n=document.querySelector('nav'); if(!n)return -1;
    var r=n.getBoundingClientRect(); if(r.height<=0||getComputedStyle(n).display==='none')return -1;
    return Math.round(r.top);
  }
  function report(){var t=navTop(); if(t!==last){last=t; post({t:'nav',top:t})}}
  setInterval(report,500); window.addEventListener('resize',report); window.addEventListener('load',report); report();
  function vis(id){var e=document.getElementById(id); return !!e&&!e.hidden&&getComputedStyle(e).display!=='none'}
  function modalOpen(){
    try{return !!document.querySelector('dialog[open]')||vis('md')||vis('sheet')||vis('mask')||vis('cp')||vis('lk')}catch(e){return false}
  }
  function blocked(el){
    if(!el||!el.closest)return false;
    if(el.closest('input,textarea,select,[contenteditable="true"]'))return true;
    if(modalOpen())return true;
    for(var n=el;n&&n!==document.documentElement;n=n.parentElement){
      if(n.scrollWidth>n.clientWidth+1&&n.scrollLeft>0){
        var ox=getComputedStyle(n).overflowX; if(ox==='auto'||ox==='scroll')return true;
      }
    }
    return false;
  }
  document.addEventListener('touchstart',function(e){post({t:'touch',block:e.touches.length!==1||blocked(e.target)})},{capture:true,passive:true});
})();
"""

    /** Màn hình khoá của Giao dịch bật/tắt thì báo cho app lớn (khoá chung cả 3 app). */
    const val TX_LOCK_WATCHER = """
(function(){
  var lk=document.getElementById('lk'); if(!lk)return; var last=null;
  function rep(){var on=lk.classList.contains('on'); if(on!==last){last=on;try{AndroidBridge.lock(on)}catch(e){}}}
  new MutationObserver(rep).observe(lk,{attributes:true,attributeFilter:['class']}); rep();
})();
"""
}
