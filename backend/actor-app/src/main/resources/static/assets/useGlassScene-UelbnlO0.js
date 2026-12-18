import{A as e,C as t,D as n,Ht as r,K as i,O as a,Q as o,Y as s,bt as c,k as l,kt as u,lt as d}from"./vendor-vue-Ck2WkQ48.js";import{t as f}from"./_plugin-vue_export-helper-BwyOT2tc.js";import{c as p}from"./language-BFrmYtzA.js";import{i as m,t as h}from"./theme-01cMfB_H.js";var g=[`title`,`aria-label`],_=[`title`,`aria-label`],v={key:0,class:`win-glyph`,viewBox:`0 0 10 10`,"aria-hidden":`true`},y={key:1,class:`win-glyph`,viewBox:`0 0 10 10`,"aria-hidden":`true`},b=[`title`,`aria-label`],x=f({__name:`WindowControls`,props:{standalone:{type:Boolean,default:!1}},setup(t){let a=typeof window<`u`&&window.holzynDesktop?window.holzynDesktop.window:null,d=!!a,f=c(!1),m=null;s(async()=>{if(a){try{f.value=await a.isMaximized()}catch{}typeof a.onMaximizedChange==`function`&&(m=a.onMaximizedChange(e=>{f.value=e}))}}),i(()=>{typeof m==`function`&&m(),m=null});function h(){a?.minimize?.()}function x(){a?.close?.()}async function S(){if(a)try{let e=await a.toggleMaximize();typeof e==`boolean`&&(f.value=e)}catch{}}return(i,a)=>d?(o(),e(`div`,{key:0,class:r([`win-controls`,{"is-standalone":t.standalone}])},[n(`button`,{class:`win-btn`,type:`button`,title:u(p)(`shell.window.minimize`),"aria-label":u(p)(`shell.window.minimizeLabel`),onClick:h},[...a[0]||=[n(`svg`,{class:`win-glyph`,viewBox:`0 0 10 10`,"aria-hidden":`true`},[n(`path`,{d:`M2 5h6`})],-1)]],8,g),n(`button`,{class:`win-btn`,type:`button`,title:f.value?u(p)(`shell.window.restore`):u(p)(`shell.window.maximize`),"aria-label":f.value?u(p)(`shell.window.restoreLabel`):u(p)(`shell.window.maximizeLabel`),onClick:S},[f.value?(o(),e(`svg`,v,[...a[1]||=[n(`path`,{d:`M2.5 2.5h5v5h-5z`},null,-1),n(`path`,{d:`M1 3.5v5.5h5.5`},null,-1)]])):(o(),e(`svg`,y,[...a[2]||=[n(`path`,{d:`M2 2h6v6H2z`},null,-1)]]))],8,_),n(`button`,{class:`win-btn is-close`,type:`button`,title:u(p)(`shell.window.close`),"aria-label":u(p)(`shell.window.closeLabel`),onClick:x},[...a[3]||=[n(`svg`,{class:`win-glyph`,viewBox:`0 0 10 10`,"aria-hidden":`true`},[n(`path`,{d:`M2.2 2.2l5.6 5.6M7.8 2.2L2.2 7.8`})],-1)]],8,b)],2)):l(``,!0)}},[[`__scopeId`,`data-v-a1fcc6ec`]]),S={speed:.4,resolution:.25,feedback:.3,vignette:1,zoom:.8,offset:0,amplitude:.6,detail:8,exposure:1,saturation:1,hue:0,temperature:0,skyTint:`#94b3ff`,smokeTint:`#ffffff`,trainTint:`#7a3033`,introEnabled:!0,introDuration:1.2,introFeather:.15,paused:!1};function C(e){let t=e.replace(`return vec4(0.58, 0.7, 1.0, 1.);`,`return vec4(skyTint, 1.);`),n=t.indexOf(`col = mix(col, vec3(0.18`),r=t.indexOf(`// loco smoke`);if(n<0||r<0)throw Error(`Train color source markers missing`);return t=t.slice(0,n)+t.slice(n,r).replace(/vec3\(([^()]*)\)/g,`trainRecolor(vec3($1))`)+t.slice(r),t=t.replace(`if(y < 0.0) col = vec3(1.0, 0.94, 0.91);`,`if(y < 0.0) col = vec3(1.0, 0.94, 0.91)*smokeTint;`).replace(`if(y < - 0.02) col = vec3(0.92, 0.85, 0.82);`,`if(y < - 0.02) col = vec3(0.92, 0.85, 0.82)*smokeTint;`),`uniform vec3 skyTint, smokeTint, trainTint;
vec3 trainRecolor(vec3 base){
  float y = dot(base, vec3(.299,.587,.114));
  return clamp(trainTint * (y / max(dot(trainTint, vec3(.299,.587,.114)), 1e-4)), 0.0, 1.0);
}
`+t}function w(e){return`uniform float intro, introFeather;
float openingLayer(float start) {
  if (intro >= 1.) return 1.;
  float width = mix(.08, .24, clamp(introFeather / .6, 0., 1.));
  return smoothstep(start, min(start + width, 1.), intro);
}
`+e.replace(`#define layer(dh, v)  if (uv.y < h + midlevel - (dh) ) return vec4(v, 1.);`,`#define layer(dh, v) { float p=openingLayer(dist>=10. ? .08+.60*(100.-dist)/90. : (dist>1.5 ? .78 : .88)); if(dist!=matchedDepth && uv.y < h + midlevel - (dh)) { matchedDepth=dist; accumulated.rgb+=(1.-accumulated.a)*p*(v); accumulated.a+=(1.-accumulated.a)*p; if(accumulated.a>=1.) return accumulated; } }`).replaceAll(`float midlevel;`,`vec4 accumulated=vec4(0.); float matchedDepth=-1.; float midlevel;`).replace(`return vec4(0.95, 0.80, 0.77, 0.);`,`return vec4(accumulated.a>0. ? accumulated.rgb/accumulated.a : vec3(0.95,0.80,0.77),accumulated.a);`).replace(`return vec4(skyTint, 1.);`,`return vec4(accumulated.rgb+(1.-accumulated.a)*mix(vec3(.008,.035,.051),skyTint,openingLayer(0.)), 1.);`).replace(`vec3 col = bg.rgb;`,`vec3 col = bg.rgb; vec3 openingBackground = col;`).replace(`col = mix(col, fg.rgb, fg.a);`,`col = mix(openingBackground, col, openingLayer(.70)); col = mix(col, fg.rgb, fg.a);`)}function ee(e){return/^#[0-9a-f]{6}$/i.test(e)?[1,3,5].map(t=>parseInt(e.slice(t,t+2),16)/255):[1,1,1]}var T=`float noise(vec2 x){
    vec2 f = fract(x);
    vec2 u = f*f*f*(f*(f*6.0-15.0)+10.0);
    vec2 du = 30.0*f*f*(f*(f-2.0)+1.0);
    
    vec2 p = floor(x);
	float a = texture(iChannel0, (p+vec2(0.0, 0.0))/1024.0).x;
	float b = texture(iChannel0, (p+vec2(1.0,0.0))/1024.0).x;
	float c = texture(iChannel0, (p+vec2(0.0,1.0))/1024.0).x;
	float d = texture(iChannel0, (p+vec2(1.0,1.0))/1024.0).x;

    
	return a+(b-a)*u.x+(c-a)*u.y+(a-b-c+d)*u.x*u.y;
}

float fbm(vec2 x, int detail){
    float a = 0.0;
    float b = 1.0;
    float t = 0.0;
    for(int i = 0; i < detail; i++){
        float n = noise(x);
        a += b*n;
        t += b;
        b *= 0.7;
        x *= 2.0; 
    
    }
    return a/t;
}

float fbm2(vec2 x, int detail){
    float a = 0.0;
    float b = 1.0;
    float t = 0.0;
    for(int i = 0; i < detail; i++){
        float n = noise(x);
        a += b*n;
        t += b;
        b *= 0.9;
        x *= 2.0; 
    
    }
    return a/t;
}

float box(vec2 uv, float x1, float x2, float y1, float y2){
    return (uv.x > x1 && uv.x < x2 && uv.y > y1 && uv.y < y2)?1.0:0.0;
} 

#define dot2(v) dot(v, v)
#define layer(dh, v)  if (uv.y < h + midlevel - (dh) ) return vec4(v, 1.);

vec4 foreground(vec2 uv, float t){
    float midlevel;
    float h;
    float disp;
    float dist;
    vec2 uv2;
    
    uv.y -= 0.2;
    // clouds foreground //////////////////////////////////////////////////////////////
    
    // c14
    midlevel = -0.1;
    disp = 1.7;
    dist = 1.0;
    uv2 = uv + vec2(t/dist + 40.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.12, vec3(0.43, 0.32, 0.31));
    layer(0.08, vec3(0.55, 0.42, 0.41));
    layer(0.04, vec3(0.66, 0.42, 0.40));
    layer(0., vec3(0.77, 0.48, 0.46));
    
    // c13
    
    midlevel = 0.05;
    disp = 1.7;
    dist = 2.0;
    uv2 = uv + vec2(t/dist + 38.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.95, 0.66, 0.48));
    layer(0.04, vec3(0.98, 0.76, 0.64));
    layer(0., vec3(0.95, 0.80, 0.77));
    
    return vec4(0.95, 0.80, 0.77, 0.);
}

vec4 background(vec2 uv, float t){
    float midlevel;
    float h;
    float disp;
    float dist;
    vec2 uv2;
    
    // clouds ///////////////////////////////////////////////////////
    
    // c12
    midlevel = 0.3;
    disp = 0.9;
    dist = 10.0;
    uv2 = uv + vec2(t/dist + 32.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.14, vec3(0.48, 0.19, 0.20));
    layer(0.1, vec3(0.68, 0.28, 0.19));
    layer(0.07, vec3(0.88, 0.38, 0.24));
    layer(0., vec3(0.95, 0.45, 0.30));
    
    // c11
    midlevel = 0.35;
    disp = 1.0;
    dist = 15.0;
    uv2 = uv + vec2(t/dist + 30.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.04, vec3(0.98, 0.76, 0.64));
    layer(0., vec3(0.95, 0.80, 0.77));
    
    // c10
    midlevel = 0.35;
    disp = 3.5;
    dist = 20.0;
    uv2 = uv + vec2(t/dist + 27.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.12, vec3(0.43, 0.32, 0.31));
    layer(0.08, vec3(0.55, 0.42, 0.41));
    layer(0.04, vec3(0.66, 0.42, 0.40));
    layer(0., vec3(0.77, 0.48, 0.46));
    
    // c9
    midlevel = 0.45;
    disp = 2.0;
    dist = 25.0;
    uv2 = uv + vec2(t/dist + 23.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.04, vec3(0.98, 0.57, 0.36));
    layer(0., vec3(1.0, 0.62, 0.44));
    
    // c8
    midlevel = 0.5;
    disp = 2.3;
    dist = 30.0;
    uv2 = uv + vec2(t/dist + 20.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.12, vec3(0.41, 0.27, 0.27));
    layer(0.08, vec3(0.53, 0.35, 0.32));
    layer(0.04, vec3(0.80, 0.24, 0.17));
    layer(0., vec3(0.99, 0.29, 0.20));
    
    // c7
    midlevel = 0.5;
    disp = 2.5;
    dist = 35.0;
    uv2 = uv + vec2(t/dist + 18.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.88, 0.38, 0.24));
    layer(0.05, vec3(0.98, 0.42, 0.28));
    layer(0., vec3(1.0, 0.48, 0.35));
    
    // c6
    midlevel = 0.6;
    disp = 2.0;
    dist = 40.0;
    uv2 = uv + vec2(t/dist + 18.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.95, 0.66, 0.48));
    layer(0., vec3(1.0, 0.76, 0.60));
    
    // c5
    midlevel = 0.75;
    disp = 3.5;
    dist = 45.0;
    uv2 = uv + vec2(t/dist + 15.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.2, vec3(1.0, 0.55, 0.33));
    layer(0.15, vec3(0.98, 0.50, 0.24));
    layer(0.1, vec3(0.90, 0.55, 0.40));
    layer(0., vec3(1.0, 0.62, 0.44));
    
    // c4
    midlevel = 0.7;
    disp = 2.7;
    dist = 50.0;
    uv2 = uv + vec2(t/dist + 12.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.04, vec3(0.73, 0.36, 0.30));
    layer(0., vec3(0.80, 0.40, 0.34));
    
    // c3
    midlevel = 0.8;
    disp = 2.7;
    dist = 60.0;
    uv2 = uv + vec2(t/dist + 9.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.93, 0.58, 0.35));
    layer(0., vec3(1.0, 0.76, 0.60));
    
    // c2
    midlevel = 0.9;
    disp = 3.0;
    dist = 70.0;
    uv2 = uv + vec2(t/dist + 7.0, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.56, 0.25, 0.22));
    layer(0.05, vec3(0.60, 0.30, 0.27));
    layer(0., vec3(0.74, 0.35, 0.30));
    
    // c1
    midlevel = 1.0;
    disp = 5.0;
    dist = 100.0;
    uv2 = uv + vec2(t/dist + 3.5, 0.0);
    h = (fbm(uv2, 8) - 0.5)*disp;
    layer(0.1, vec3(0.92, 0.85, 0.82));
    layer(0., vec3(1.0, 0.94, 0.91));
    
    return vec4(0.58, 0.7, 1.0, 1.);
}

void mainImage( out vec4 fragColor, in vec2 fragCoord )
{
    vec2 uv = fragCoord/iResolution.y;
    //uv.x += iTime;
    float t = iTime*4.0;
    vec4 bg = background(uv, t);
    
    vec4 fg = vec4(0.);
    int n = 5;
    if (uv.y < 0.5)
    for (int i = 0; i < n; i++){
        fg += foreground(uv, t+4.*float(i)/float(n)/60.) / (float(n));
    }
    
    vec3 col = bg.rgb;
    // train /////////////////////////////////////////////////////////////////////
    float k;
    float midlevel;
    float h;
    float disp;
    float dist;
    vec2 uv2;
    uv.y -= 0.2;
    // choo choo
    k = 1.0;
    uv2 = fract(uv*9.0);
    float wagon = 1.0;
    wagon *= 1.0 - step(0.45, uv.x);
    wagon *= 1.0 - step(0.115, uv.y);
    wagon *= step(0.103, uv.y);
    wagon *= step(0.05, 1.0 - abs(uv2.x*2.0 - 1.0));
    
    float join = 1.0; 
    join *= 1.0 - step(0.45, uv.x);
    join *= 1.0 - step(0.11, uv.y);
    join *= step(0.107, uv.y);
    
    
    float roof = 1.0;
    roof *= 1.0 - step(0.45, uv.x);
    roof *= 1.0 - step(0.117, uv.y);
    roof *= step(0.11, uv.y);
    roof *= step(0.15, 1.0 - abs(uv2.x*2.0 - 1.0));
    
    float loco = box(uv, 0.45, 0.5, 0.103, 0.112);
    float chem1 = box(uv, 0.49, 0.495, 0.103, 0.12);
    float chem2 = box(uv, 0.488, 0.496, 0.12, 0.123);
    float locoRoof = box(uv, 0.443, 0.47, 0.11, 0.117);
    
    float wheel = 1.0 - step(0.00004, dot2(uv - vec2(0.457, 0.106)));
    wheel += 1.0 - step(0.00002, dot2(uv - vec2(0.487, 0.105)));
    wheel += 1.0 - step(0.00002, dot2(uv - vec2(0.497, 0.105)));
    
    if (uv.x < 0.45 && uv.y > 0.025 && uv.y < 0.2){
        wheel += 1.0 - step(0.002, dot2(uv2 - vec2(0.2, 0.95)));
        wheel += 1.0 - step(0.002, dot2(uv2 - vec2(0.8, 0.95)));
    }
    col = mix(col, vec3(0.18, 0.12, 0.15), join);
    col =  mix(col, vec3(0.48, 0.19, 0.20), wagon);
    col = mix(col, vec3(0.18, 0.12, 0.15), roof);
    
    col = mix(col, vec3(0.38, 0.19, 0.20), loco);
    col = mix(col, vec3(0.38, 0.19, 0.20), chem1);
    col = mix(col, vec3(0.18, 0.12, 0.15), locoRoof);
    col = mix(col, vec3(0.18, 0.12, 0.15), chem2 + wheel);
    // loco smoke //////
    
    dist = 5.0;
    uv2 = uv + vec2(t/dist + 3.5, 0.0);
    uv2.x -= t/dist*0.2;
    h = fbm2(uv2, 8) - 0.55;
    
    if(uv.x < 0.49){
        float x = -uv.x + 0.49;
        float y = abs(uv.y + h*0.4 - 0.16*sqrt(x) - 0.12) - 0.8*x*exp(-x*10.0);
        if(y < 0.0) col = vec3(1.0, 0.94, 0.91);
        if(y < - 0.02) col = vec3(0.92, 0.85, 0.82);
    }
    
    //bridge ///////
    dist = 5.0;
    uv2 = uv + vec2(t/dist + 32.5, 0.0);
    uv2.x = fract(uv2.x*3.0);
    k = 1.0;
    k *= smoothstep(0.001, 0.003, abs(uv2.y - pow(uv2.x - 0.5, 2.0)*0.15 - 0.12));
    k *= min(step(0.05, 1.0 - abs(uv2.x*2.0 - 1.0))
         +   step(0.17, uv2.y), 1.0);
    k *= min(smoothstep(0.02, 0.05, 1.0 - abs(uv2.x*2.0 - 1.0))
         +   step(0.177, uv2.y), 1.0);
         
    k *= min(step(0.1, uv2.y)
           + smoothstep(-0.09, -0.085, -uv2.y - 0.001/(1.0 - abs(uv2.x*2.0 - 1.0))), 1.0);
           
    k *= min(smoothstep(0.05, 0.2, 1.0 - abs(fract(uv2.x*16.0)*2.0 - 1.0))
         +   step(0.12, uv2.y - pow(uv2.x - 0.5, 2.0)*0.15)
         +   step(-0.1, -uv2.y), 1.0);
    col = mix(vec3(0.29, 0.09, 0.08)*smoothstep(-0.08, 0.08, uv.y), col, k);
    
    
    
    col = mix(col, fg.rgb, fg.a);

    // Output to screen
    uv = fragCoord/iResolution.xy;
    col = mix(col, texture(iChannel1, uv).rgb, 0.3);
    fragColor = vec4(col,1.0);
}

`,E=`#version 300 es
precision highp float;
uniform sampler2D scene;
uniform vec2 resolution;
uniform float vignette;
uniform float exposure, saturation;
uniform float hue, temperature;
uniform float intro, introFeather;
out vec4 color;
void main(){
vec2 uv=gl_FragCoord.xy/resolution;
vec3 col=texture(scene,uv).rgb;
if(hue!=0.){
  vec3 axis=normalize(vec3(1.));
  float angle=radians(hue);
  col=col*cos(angle)+cross(axis,col)*sin(angle)+axis*dot(axis,col)*(1.-cos(angle));
}
col*=vec3(1.+temperature*.25,1.,1.-temperature*.25);
col=max(col,vec3(0.));
col=mix(vec3(dot(col,vec3(.2126,.7152,.0722))),col,saturation)*exposure;
col*=mix(1.,.5+.5*pow(max(16.*uv.x*uv.y*(1.-uv.x)*(1.-uv.y),0.),.2),vignette);
if(intro<1.){
  float eased=intro*intro*(3.-2.*intro);
  float edge=mix(-introFeather,1.+introFeather,eased);
  float reveal=1.-smoothstep(edge-introFeather,edge+introFeather,uv.x);
  col=mix(vec3(.008,.035,.051),col,reveal);
}
color=vec4(col,1.);
}
`,te=`#version 300 es
in vec2 p;void main(){gl_Position=vec4(p,0,1);}`,ne=`#version 300 es
precision highp float;
uniform vec3 iResolution;uniform float iTime,uFeedback,zoom,offset,amplitude,uDetail;uniform sampler2D iChannel0,iChannel1;out vec4 result;
`+w(C(T)).replace(`texture(iChannel1, uv).rgb, 0.3`,`texture(iChannel1, uv).rgb, uFeedback`).replace(`vec2 uv = fragCoord/iResolution.y;`,`vec2 uv = (fragCoord/iResolution.y - .5*iResolution.xy/iResolution.y)/zoom + .5*iResolution.xy/iResolution.y; uv.y -= offset;`).replaceAll(`(fbm(uv2, 8) - 0.5)*disp`,`(fbm(uv2, 8) - 0.5)*disp*amplitude`).replaceAll(`i < detail;`,`i < min(detail, int(uDetail));`)+`
void main(){mainImage(result,gl_FragCoord.xy);}`;function D(e,t,n,r){r||={};let i=e,a=i.getContext(`webgl2`,{alpha:!1,antialias:!1,depth:!1});if(!a)throw Error(`WebGL 2 is required`);let o=[],s=[],c=[],l=[],u=0,d=0,f=0,p=0,m=0,h=0,g=!1,_=!1,v=+!!t.current.paused;function y(e){let t=a.createProgram();o.push(t);for(let[n,r]of[[a.VERTEX_SHADER,te],[a.FRAGMENT_SHADER,e]]){let e=a.createShader(n);if(a.shaderSource(e,r),a.compileShader(e),!a.getShaderParameter(e,a.COMPILE_STATUS)){let t=a.getShaderInfoLog(e);throw a.deleteShader(e),Error(t||`Shader error`)}a.attachShader(t,e),a.deleteShader(e)}if(a.bindAttribLocation(t,0,`p`),a.linkProgram(t),!a.getProgramParameter(t,a.LINK_STATUS))throw Error(a.getProgramInfoLog(t)||`Link error`);return t}function b(){let e=a.createTexture();return s.push(e),a.bindTexture(a.TEXTURE_2D,e),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_MIN_FILTER,a.LINEAR),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_MAG_FILTER,a.LINEAR),e}function x(){_=!0,cancelAnimationFrame(u),o.forEach(e=>a.deleteProgram(e)),s.forEach(e=>a.deleteTexture(e)),c.forEach(e=>a.deleteBuffer(e)),l.forEach(e=>a.deleteFramebuffer(e))}try{let e=y(ne.replace(`t+4.*float(i)/float(n)/60.`,`t+(4./3.)*float(i)/float(n)/60.`)),o=y(E),s=(e,t)=>Object.fromEntries(t.map(t=>[t,a.getUniformLocation(e,t)])),S=[`skyTint`,`smokeTint`,`trainTint`],C=s(e,[`iResolution`,`iTime`,`iChannel0`,`iChannel1`,`uFeedback`,`zoom`,`offset`,`amplitude`,`uDetail`,`intro`,`introFeather`,...S]),w=s(o,[`resolution`,`scene`,`vignette`,`exposure`,`saturation`,`hue`,`temperature`,`intro`,`introFeather`]),T=a.createBuffer();c.push(T),a.bindBuffer(a.ARRAY_BUFFER,T),a.bufferData(a.ARRAY_BUFFER,new Float32Array([-1,-1,3,-1,-1,3]),a.STATIC_DRAW),a.enableVertexAttribArray(0),a.vertexAttribPointer(0,2,a.FLOAT,!1,0,0);let te=b(),D=new Uint8Array(1048576),O=93451;for(let e=0;e<D.length;e++)O^=O<<13,O^=O>>>17,O^=O<<5,D[e]=O&255;a.texImage2D(a.TEXTURE_2D,0,a.R8,1024,1024,0,a.RED,a.UNSIGNED_BYTE,D),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_S,a.REPEAT),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_T,a.REPEAT);let k=[b(),b()];for(let e of k)a.bindTexture(a.TEXTURE_2D,e),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_S,a.CLAMP_TO_EDGE),a.texParameteri(a.TEXTURE_2D,a.TEXTURE_WRAP_T,a.CLAMP_TO_EDGE),l.push(a.createFramebuffer());let A=matchMedia(`(prefers-reduced-motion: reduce)`),j=15e5,M=Math.round(t.current.detail),N=0,P=0;function F(){_||u||document.hidden||!document.hasFocus()||(u=requestAnimationFrame(Z))}let I=new Map;function L(e,t){e&&I.get(e)!==t&&(a.uniform1f(e,t),I.set(e,t))}function R(e,t){e&&I.get(e)!==t&&(a.uniform3f(e,...ee(t)),I.set(e,t))}let z=i.getBoundingClientRect(),B=z.width,V=z.height,H=1,U=1,W=t.current.resolution,G=a.getParameter(a.MAX_VIEWPORT_DIMS);function K(){let e=Math.min(devicePixelRatio||1,1.5)*W,t=Math.max(1,Math.min(G[0],Math.round(B*e))),n=Math.max(1,Math.min(G[1],Math.round(V*e)));if(t*n>j){let e=Math.sqrt(j/(t*n));t=Math.max(1,Math.round(t*e)),n=Math.max(1,Math.round(n*e))}H=t,U=n}K();let q=-1,J=new Map;function Y(e,t){J.get(e)!==t&&(q!==e&&(a.activeTexture(a.TEXTURE0+e),q=e),a.bindTexture(a.TEXTURE_2D,t),J.set(e,t))}function X(e){q!==e&&(a.activeTexture(a.TEXTURE0+e),q=e)}Y(0,te),k.forEach((e,t)=>Y(t+1,e)),a.useProgram(e),a.uniform1i(C.iChannel0,0),a.uniform1i(C.iChannel1,1),a.useProgram(o),a.uniform1i(w.scene,2);function Z(n){u=0;let s=t.current,c=n-(d||n);if(d&&(N=N===0?c:N*.85+c*.15,P=N>42?Math.max(-8,P-1):N<=24?Math.min(16,P+1):0,P<=-3&&M>4?(M--,P=0):P>=10&&M<Math.round(s.detail)&&(M++,P=0)),!s.introEnabled||A.matches?v=1:s.paused||(v=Math.min(1,v+Math.min(c/1e3,.05)/s.introDuration)),v>=1&&r.onIntroDone){let e=r.onIntroDone;r.onIntroDone=null,e()}!s.paused&&!A.matches&&(f+=Math.min(c/1e3,.05)*s.speed),d=n;let _=H,y=U;(p!==_||m!==y)&&(p=_,m=y,i.width=p,i.height=m,g=!1,k.forEach((e,t)=>{Y(t+1,e),X(t+1),a.texImage2D(a.TEXTURE_2D,0,a.RGBA,p,m,0,a.RGBA,a.UNSIGNED_BYTE,null),a.bindFramebuffer(a.FRAMEBUFFER,l[t]??null),a.framebufferTexture2D(a.FRAMEBUFFER,a.COLOR_ATTACHMENT0,a.TEXTURE_2D,e,0),a.clearColor(0,0,0,1),a.clear(a.COLOR_BUFFER_BIT)}),a.useProgram(e),a.uniform3f(C.iResolution,p,m,1),a.useProgram(o),a.uniform2f(w.resolution,p,m),a.viewport(0,0,p,m));let b=1-h;a.bindFramebuffer(a.FRAMEBUFFER,l[b]??null),a.useProgram(e),a.uniform1i(C.iChannel1,h+1);for(let e of S)R(C[e],s[e]);L(C.zoom,s.zoom),L(C.offset,s.offset),L(C.amplitude,s.amplitude),L(C.uDetail,M),L(C.intro,v),L(C.introFeather,s.introFeather),L(C.iTime,f),L(C.uFeedback,g&&v>=1?s.feedback:0),a.drawArrays(a.TRIANGLES,0,3),a.bindFramebuffer(a.FRAMEBUFFER,null),a.useProgram(o),a.uniform1i(w.scene,b+1),L(w.intro,1),L(w.introFeather,s.introFeather),L(w.vignette,s.vignette),L(w.exposure,s.exposure),L(w.saturation,s.saturation),L(w.hue,s.hue),L(w.temperature,s.temperature),a.drawArrays(a.TRIANGLES,0,3),h=b,g=!0,!s.paused&&!A.matches&&(s.speed!==0||v<1)&&F()}let Q=()=>{cancelAnimationFrame(u),u=0,d=0,g=!1,W!==t.current.resolution&&(W=t.current.resolution,K()),M=Math.max(4,Math.min(M,Math.round(t.current.detail))),F()};n.current=Q;let $,re=()=>{$&&$.removeEventListener(`change`,re),$=matchMedia(`(resolution: `+(devicePixelRatio||1)+`dppx)`),$.addEventListener(`change`,re),K(),Q()};re();let ie=new ResizeObserver(([e])=>{e&&(B=e.contentRect.width,V=e.contentRect.height,K(),Q())});return ie.observe(i),document.addEventListener(`visibilitychange`,Q),A.addEventListener(`change`,Q),window.addEventListener(`focus`,Q),window.addEventListener(`blur`,Q),F(),()=>{ie.disconnect(),$&&$.removeEventListener(`change`,re),document.removeEventListener(`visibilitychange`,Q),A.removeEventListener(`change`,Q),window.removeEventListener(`focus`,Q),window.removeEventListener(`blur`,Q),n.current=()=>{},x()}}catch(e){throw x(),e}}var O=.3,k=.3,A=f({__name:`CloudTrainBackground`,props:{overrides:{type:Object,default:()=>({})}},setup(e){let r=e,l=c(null),u={current:()=>{}},f=null,p=null,h={skyTint:`#0d1f3c`,smokeTint:`#b9c8e0`,trainTint:`#5c2a30`,exposure:.7,saturation:.78,temperature:-.22},g=c(document.documentElement.hasAttribute(`data-theme`)),_=m().effectiveAccent;function v(e,t,n){let r=e=>[1,3,5].map(t=>parseInt(e.slice(t,t+2),16)),i=e=>`#`+e.map(e=>Math.max(0,Math.min(255,Math.round(e))).toString(16).padStart(2,`0`)).join(``),a=r(e),o=r(t);return i(a.map((e,t)=>e*(1-n)+o[t]*n))}function y(){let e={...S};g.value&&Object.assign(e,h),Object.assign(e,r.overrides);let t=String(_.value||``);return/^#[0-9a-f]{6}$/i.test(t)&&(e.skyTint=v(e.skyTint,t,O),e.smokeTint=v(e.smokeTint,t,k)),e}let b={current:y()};function x(){Object.assign(b.current,y()),u.current()}return s(()=>{let e=l.value;if(e){try{f=D(e,b,u,{})}catch(e){console.error(`[CloudTrainBackground] render failed:`,e)}p=new MutationObserver(()=>{let e=document.documentElement.hasAttribute(`data-theme`);e!==g.value&&(g.value=e,x())}),p.observe(document.documentElement,{attributes:!0,attributeFilter:[`data-theme`]})}}),d(()=>r.overrides,()=>x(),{deep:!0}),d(_,()=>x()),i(()=>{if(p&&=(p.disconnect(),null),f){try{f()}catch{}f=null}}),(e,r)=>(o(),a(t,{to:`body`},[n(`canvas`,{ref_key:`canvasRef`,ref:l,class:`ctbg-canvas`,"aria-hidden":`true`},null,512)]))}},[[`__scopeId`,`data-v-21de19bf`]]),j=Object.freeze({cell:10,life:600,jitter:.15,colorBias:.5,spawnRate:100,maxTiles:420,maxPerFrame:60,dtClamp:.1,burstWidth:120,burstHeight:60}),M=Object.freeze({rate:3,rings:5,spacing:1,stagger:150,life:600,peak:1,rim:.75,bloom:1,density:1}),N=Object.freeze({period:1e4,density:45,peak:.22,width:90,angle:18,life:1100}),P=[`button`,`a`,`input`,`textarea`,`select`,`[role="button"]`,`[contenteditable="true"]`,`.el-dialog`,`.el-overlay`,`.el-popper`,`.el-message-box`,`.shell-topbar`,`.shell-sidebar-slot`,`canvas`].join(`,`),F=`(prefers-reduced-motion: reduce)`,I=`(pointer: coarse)`,L=[-42,-21,19,38,58],R=[-8,6,-6,8,-4],z=[6,-6,4,-4,8],B=`#4176e6`;function V(e,t,n){return Math.min(n,Math.max(t,e))}function H(e){let t=/^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(String(e||``).trim());if(!t)return null;let n=t[1];n.length===3&&(n=n.split(``).map(e=>e+e).join(``));let r=parseInt(n.slice(0,2),16)/255,i=parseInt(n.slice(2,4),16)/255,a=parseInt(n.slice(4,6),16)/255,o=Math.max(r,i,a),s=Math.min(r,i,a),c=(o+s)/2,l=o-s;if(!l)return{h:0,s:0,l:c*100};let u=l/(1-Math.abs(2*c-1)),d;return d=o===r?(i-a)/l%6:o===i?(a-r)/l+2:(r-i)/l+4,d*=60,d<0&&(d+=360),{h:d,s:u*100,l:c*100}}function U(e,t,n){return`hsl(${Math.round(e)}, ${Math.round(t)}%, ${Math.round(n)}%)`}function W(e,t={}){let n=!!t.dark,r=H(e)||H(t.fallback||B),i=n?58:42,a=n?72:58;return{brush:U(r.h,V(r.s,45,88),V(r.l,i,a)),neighbors:L.map((e,t)=>U((r.h+e+360)%360,V(r.s+R[t],38,92),V(r.l+z[t],i-4,a+4)))}}function G(e,t={}){let n=!!t.dark,r=H(e)||H(t.fallback||B),i=Math.min(10,Math.max(7,Math.round(t.count)||8)),a=n?52:46,o=n?74:62,s=[];for(let e=0;e<i;e++){let t=((i===1?.5:e/(i-1))-.5)*40,n=(e%2==0?1:-1)*(2+e%3*1.5),c=[3,-2,0,-3,3,-1,2,-3,0,2][e%10];s.push(U((r.h+t+360)%360,V(r.s+c,52,92),V(r.l+n,a,o)))}return s}function K(e){if(e instanceof Element){let t=e.getBoundingClientRect();return{x:t.left+t.width/2,y:t.top+t.height/2}}return e&&Number.isFinite(e.x)&&Number.isFinite(e.y)?{x:e.x,y:e.y}:{x:window.innerWidth/2,y:window.innerHeight/2}}function q(e,t={}){if(!e)throw Error(`createGridTileFx: hostEl 不能为空`);let n=t.mode===`overlay`?`overlay`:`background`,r=Math.max(0,Math.floor(Number(t.seed)||0)),i=typeof t.palette==`function`?t.palette:()=>t.palette,a=window.matchMedia(F),o=window.matchMedia(I),s=!1,c=!1,l=!1,u=document.hidden,d=0,f=0,p=0,m=null,h=0,g=[],_=0,v=0,y=new Map;function b(){return s&&!c&&!l&&!u&&!a.matches}function x(){let e=i?i():null;if(!e)return U(219,76,58);let t=Array.isArray(e.neighbors)?e.neighbors:[];return t.length?Math.random()<j.colorBias?e.brush:t[Math.random()*t.length|0]:e.brush}function S(n,r,i){if(n<0||r<0)return;e.childElementCount>=j.maxTiles&&e.firstElementChild?.remove();let a=i&&i.kind,o=document.createElement(`div`);if(o.className=a===`ripple`?`gtb-tile is-rip`:a===`wave`?`gtb-tile is-wave`:`gtb-tile`,o.style.left=`${n*j.cell}px`,o.style.top=`${r*j.cell}px`,o.style.backgroundColor=i&&i.color||x(),a===`ripple`)o.style.setProperty(`--peak`,String(i.peak==null?M.peak:i.peak)),o.style.setProperty(`--bloom`,String(M.bloom)),o.style.animationDuration=`${M.life}ms`;else if(a===`wave`)o.style.setProperty(`--peak`,String(i.peak==null?N.peak:i.peak)),o.style.animationDuration=`${N.life}ms`;else{let e=j.life*j.jitter,t=j.life-e+Math.random()*e*2;o.style.animationDuration=`${Math.round(t)}ms`}o.addEventListener(`animationend`,()=>o.remove(),{once:!0}),e.appendChild(o),t.onSpawn?.(o)}function C(e,t){S(e,t)}function w(e,t,n,r){let i=Math.abs(n-e),a=-Math.abs(r-t),o=e<n?1:-1,s=t<r?1:-1,c=i+a,l=e,u=t,d=0;for(;d++<500&&(C(l,u),l!==n||u!==r);){let e=2*c;e>=a&&(c+=a,l+=o),e<=i&&(c+=i,u+=s)}}function ee(e){if(!b()||n!==`background`||e.pointerType===`touch`)return;let t=e.target;if(t instanceof Element&&t.closest(P)){m=null;return}let r=Math.floor(e.clientX/j.cell),i=Math.floor(e.clientY/j.cell);m&&m.x===r&&m.y===i||(m?w(m.x,m.y,r,i):C(r,i),m={x:r,y:i})}function T(){m=null}function E(e){if(e<=0)return 0;let t=Math.max(1,Math.floor(window.innerWidth/j.cell)),n=Math.max(1,Math.floor(window.innerHeight/j.cell));for(let r=0;r<e;r++)C(Math.random()*t|0,Math.random()*n|0);return e}function te(e){let t=y.get(e);if(t)return t;let n=e*M.spacing,r=[];if(e===0)r.push({dx:0,dy:0});else for(let e=-n;e<=n;e++)for(let t=-n;t<=n;t++)Math.round(Math.hypot(e,t))===n&&r.push({dx:e,dy:t});return r.sort((e,t)=>Math.atan2(e.dy,e.dx)-Math.atan2(t.dy,t.dx)),y.set(e,r),r}function ne(e){let t=Math.max(1,Math.floor(window.innerWidth/j.cell)),n=Math.max(1,Math.floor(window.innerHeight/j.cell));g.push({cx:Math.random()*t|0,cy:Math.random()*n|0,t0:e,next:0,color:x()})}function D(e,t){let n=te(t),r=Math.max(1,M.rings-1),i=Math.max(.08,M.peak*(1-M.rim*(t/r))),a=Math.max(1,Math.round(M.density));for(let t=0;t<n.length;t++)a>1&&t%a!==0||S(e.cx+n[t].dx,e.cy+n[t].dy,{kind:`ripple`,peak:i,color:e.color})}function O(e){for(let t=g.length-1;t>=0;t--){let n=g[t];for(;n.next<M.rings&&e-n.t0>=n.next*M.stagger;)D(n,n.next),n.next++;n.next>=M.rings&&g.splice(t,1)}}function k(e,t){_||=e;let n=window.innerWidth,r=window.innerHeight,i=N.period,a=((e-_)%i+i)%i/i,o=N.angle*Math.PI/180,s=Math.cos(o),c=Math.sin(o),l=Math.abs(n*s)+Math.abs(r*c),u=-N.width/2+a*(l+N.width);v+=N.density*t;let d=v|0;if(d<=0)return;v-=d,d=Math.min(d,12);let f=-c,p=s,m=Math.hypot(n,r),h=0;for(;d>0&&h++<80;){let e=(Math.random()*2-1)*m,t=(Math.random()-.5)*N.width,i=u*s+e*f+t*s,a=u*c+e*p+t*c;i<0||a<0||i>=n||a>=r||(S(Math.floor(i/j.cell),Math.floor(a/j.cell),{kind:`wave`,peak:N.peak*(.55+Math.random()*.45),color:x()}),d--)}}function A(e){if(n!==`background`||!b()){d=0;return}d=requestAnimationFrame(A);let t=Math.min((e-(f||e))/1e3,j.dtClamp);f=e;let r=o.matches,i=r?j.spawnRate/2:j.spawnRate;p+=i*t;let a=p|0;for(a>0&&(p-=a,E(Math.min(a,j.maxPerFrame))),h+=(r?M.rate/2:M.rate)*t;h>=1;)--h,ne(e);g.length&&O(e),k(e,t)}function L(){d||!b()||(f=0,d=requestAnimationFrame(A))}function R(){d&&cancelAnimationFrame(d),d=0,p=0,h=0,v=0,_=0,f=0}function z(){e.textContent=``,m=null,h=0,g.length=0,_=0,v=0}function B(){!s||c||(n===`background`&&b()?L():R(),a.matches&&z())}function H(){u=document.hidden,B()}function W(){B()}function G(){T()}function q(){T()}function J(){document.addEventListener(`visibilitychange`,H),n===`background`&&(document.addEventListener(`pointerleave`,q),window.addEventListener(`blur`,G),window.addEventListener(`pointermove`,ee,{passive:!0})),a.addEventListener?.(`change`,W),o.addEventListener?.(`change`,W)}function Y(){document.removeEventListener(`visibilitychange`,H),n===`background`&&(document.removeEventListener(`pointerleave`,q),window.removeEventListener(`blur`,G),window.removeEventListener(`pointermove`,ee)),a.removeEventListener?.(`change`,W),o.removeEventListener?.(`change`,W)}function X(e,t){if(c||a.matches)return 0;let n=Math.max(0,Math.floor(Number(e)||0)),r=Math.max(0,window.innerWidth-j.cell),i=Math.max(0,window.innerHeight-j.cell);for(let e=0;e<n;e++){let e=V(t.x+(Math.random()-.5)*j.burstWidth,0,r),n=V(t.y+(Math.random()-.5)*j.burstHeight,0,i);C(Math.floor(e/j.cell),Math.floor(n/j.cell))}return n}let Z={start(){return s||c?Z:(s=!0,u=document.hidden,J(),B(),n===`background`&&r>0&&b()&&E(r),Z)},pause(){return l=!0,B(),Z},resume(){return l=!1,B(),Z},seed(e){return!s||c||a.matches?0:E(Math.max(0,Math.floor(Number(e)||0)))},burstAt(e,t=12){return!s||c?0:X(t,K(e))},setPalette(e){return i=typeof e==`function`?e:()=>e,Z},clear:z,destroy(){c||(c=!0,R(),Y(),e.textContent=``,m=null,g.length=0)}};return Z}var J={class:`gtb`,"aria-hidden":`true`},Y=f({__name:`GridTileBackground`,props:{seed:{type:Number,default:0}},setup(t){let r=t,a=c(null),l=m(),u=null;function f(){let e=document.documentElement.hasAttribute(`data-theme`);return W(l.effectiveAccent.value,{dark:e,fallback:h})}return s(()=>{let e=a.value;e&&(u=q(e,{mode:`background`,palette:f,seed:r.seed}),u.start())}),d(()=>r.seed,e=>{e>0&&u?.seed(e)}),i(()=>{u?.destroy(),u=null}),(t,r)=>(o(),e(`div`,J,[r[0]||=n(`div`,{class:`gtb-grid`},null,-1),n(`div`,{ref_key:`tilesEl`,ref:a,class:`gtb-tiles`},null,512)]))}},[[`__scopeId`,`data-v-921b5b91`]]),X=`holzyn-glass`;function Z(){s(()=>{try{document.body.classList.add(X)}catch{}}),i(()=>{try{document.body.classList.remove(X)}catch{}})}export{q as a,G as i,Y as n,A as o,W as r,x as s,Z as t};