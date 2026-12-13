// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.web

/** Only operates on existing controls in QQ's document. OAuth URLs and state stay untouched. */
object QqPageAssist {
    fun accepts(raw: String): Boolean = runCatching {
        val host=java.net.URI(raw).host.orEmpty().lowercase()
        host=="xui.ptlogin2.qq.com" || host=="ui.ptlogin2.qq.com" || host=="graph.qq.com"
    }.getOrDefault(false)
    val reveal = """
        (function(){
          var count=0;
          function visit(doc){
            ['#open','#open_app','#openApp','#btn_open','#btnOpen','#onekey','#onekey_login','#btnAuthorize','#authorize_button','#ptlogin_quick_submit','#go'].forEach(function(selector){
              var e=doc.querySelector(selector);if(!e)return;
              e.style.setProperty('visibility','visible','important');e.style.setProperty('opacity','1','important');
              if(getComputedStyle(e).display==='none')e.style.setProperty('display','block','important');
              e.style.setProperty('min-height','44px','important');
              if(!e.textContent.trim())e.textContent='QQ 授权';count++;
            });
            Array.from(doc.querySelectorAll('iframe')).forEach(function(f){try{if(f.contentDocument)visit(f.contentDocument);}catch(e){}});
          }
          visit(document);return count;
        })();
    """.trimIndent()
    val activate = """
        (function(){
          function find(doc){
            var ids=['#open','#open_app','#openApp','#btn_open','#btnOpen','#onekey','#onekey_login','#btnAuthorize','#authorize_button','#ptlogin_quick_submit','#go'];
            for(var i=0;i<ids.length;i++){var e=doc.querySelector(ids[i]);if(e && !e.disabled){e.click();return true;}}
            var controls=Array.from(doc.querySelectorAll('button,a,[role="button"],input[type="button"],input[type="submit"]'));
            for(var j=0;j<controls.length;j++){var c=controls[j],t=(c.innerText||c.value||'').trim();if(/^(打开QQ|打开 QQ|QQ授权|QQ 授权|一键登录|一键授权|授权并登录|QQ快捷登录|QQ 快捷登录)$/.test(t) && !c.disabled){c.click();return true;}}
            var frames=doc.querySelectorAll('iframe');for(var k=0;k<frames.length;k++){try{if(frames[k].contentDocument && find(frames[k].contentDocument))return true;}catch(e){}}
            return false;
          }
          return find(document);
        })();
    """.trimIndent()
}
