package com.cahangir.launcher.feature.flight.intro

/**
 * GLSL ES 1.0 shaders of the entry scene. Copied from the approved preview and Copilot's copilot/web/intro/intro.js
 * so phone and PC play the same scene. Change them in both places together.
 */
internal object IntroShaders {
    private const val NOISE = """
float hh(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
float vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
 return mix(mix(hh(i),hh(i+vec2(1,0)),f.x),mix(hh(i+vec2(0,1)),hh(i+vec2(1,1)),f.x),f.y);}"""
    private const val XF = """uniform vec3 u_xf;uniform vec2 u_res;
vec4 clip(vec2 lp){vec2 s=lp*u_xf.x+u_xf.yz;vec2 c=s/u_res*2.-1.;return vec4(c.x,-c.y,0.,1.);}"""

    const val BG_VS = "attribute vec2 a;varying vec2 v;void main(){v=a*.5+.5;v.y=1.-v.y;gl_Position=vec4(a,0.,1.);}"
    const val BG_FS = """precision mediump float;varying vec2 v;
uniform vec2 u_res,u_hor;uniform float u_a,u_glow,u_t,u_flash,u_green,u_w;
uniform vec3 u_l1,u_c1,u_l2,u_c2;$NOISE
void main(){vec2 p=v*u_res;
 vec3 c=mix(vec3(.012,.026,.046),vec3(.0,.004,.012),v.y);
 vec2 d=(p-u_hor)/vec2(u_w,u_w*.22);c+=vec3(.09,.15,.25)*exp(-dot(d,d)*1.4)*u_glow*.6;
 vec2 d2=(p-u_hor+vec2(0.,u_w*.38))/vec2(u_w*1.05,u_w*.62);c+=vec3(.025,.05,.09)*exp(-dot(d2,d2)*1.3)*u_glow;
 float a1=length(p-u_l1.xy)/(u_w*.30);c+=u_c1*u_l1.z*(exp(-a1*a1*2.)+.18/(1.+a1*5.));
 float a2=length(p-u_l2.xy)/(u_w*.30);c+=u_c2*u_l2.z*(exp(-a2*a2*2.)+.18/(1.+a2*5.));
 vec3 gr=mix(vec3(.018,.12,.058),vec3(.004,.03,.016),clamp(length(v-.5)*1.5,0.,1.));
 c=mix(c,gr,u_green);c+=vec3(.32,1.,.62)*u_flash;
 c*=mix(.5,1.,smoothstep(1.2,.3,length((v-.5)*vec2(1.,.92))));
 c+=(hh(p+fract(u_t)*91.)-.5)*.014;
 gl_FragColor=vec4(c*u_a,u_a);}"""

    const val LOGO_VS = """attribute vec2 a;uniform vec2 u_size;varying vec2 v_uv,v_px;$XF
void main(){vec2 p=a*u_size;v_uv=a;v_px=p;gl_Position=clip(p);}"""
    const val LOGO_FS = """precision highp float;varying vec2 v_uv,v_px;
uniform sampler2D u_col,u_meta;uniform float u_p1,u_p2,u_p3,u_p4,u_p5,u_p6,u_t,u_glint,u_diss,u_span,u_a;
uniform vec2 u_jet,u_dir;$NOISE
void main(){vec4 c=texture2D(u_col,v_uv);if(c.a<.003)discard;
 vec4 m=texture2D(u_meta,v_uv);float s=(m.r*65280.+m.g*255.)/65535.;float id=floor(m.b*255.+.5);if(id<.5)discard;
 float p=0.,soft=.012,fw=6.;vec3 hot=vec3(1.);
 if(id<1.5){p=u_p1;soft=.02;hot=vec3(1.,.97,.9);}
 else if(id<4.5){p=id<2.5?u_p2:id<3.5?u_p3:u_p4;soft=.03;fw=5.;hot=vec3(1.,.8,.45);
   s+=(vn(v_px*vec2(.05,.016)+vec2(0.,-u_t*2.6))-.5)*.11*(1.-clamp(p-.2,0.,1.));}
 else if(id<5.5||id>7.5){p=u_p5;soft=.006;fw=9.;hot=vec3(.85,.96,1.);}
 else{p=u_p6;soft=.012;hot=vec3(.7,.95,1.);}
 float e=p-s;float vis=smoothstep(0.,soft,e);float front=vis*(1.-smoothstep(0.,soft*fw,e));
 vec3 rgb=c.rgb*vis+hot*front*1.5;
 float a=c.a*vis;
 float g=dot(v_px,vec2(.82,.57))/u_span;float gq=(g-u_glint)/.03;float band=exp(-gq*gq);rgb+=vec3(1.)*band*.55*vis;
 float dd=dot(u_jet-v_px,u_dir)/u_span+(vn(v_px*.03)-.5)*.12;float de=dd-u_diss;
 float keep=smoothstep(0.,.035,de);rgb+=vec3(.32,1.,.62)*(1.-smoothstep(0.,.09,de))*step(0.,de)*1.6;
 a*=keep;rgb*=keep;
 gl_FragColor=vec4(rgb*c.a,a)*u_a;}"""

    const val SPR_VS = """attribute vec2 a;uniform vec2 u_sz,u_piv,u_pos,u_sc,u_sd,u_lsize;uniform float u_rot,u_str;
varying vec2 v_uv,v_m;$XF
void main(){vec2 p=a*u_sz-u_piv;float al=dot(p,u_sd);p=p+u_sd*al*(u_str-1.);p*=u_sc;
 float cs=cos(u_rot),sn=sin(u_rot);p=vec2(p.x*cs-p.y*sn,p.x*sn+p.y*cs)+u_pos;
 v_uv=a;v_m=p/u_lsize;gl_Position=clip(p);}"""
    const val SPR_FS = """precision highp float;varying vec2 v_uv,v_m;uniform sampler2D u_tex,u_col,u_meta;
uniform float u_a,u_occ,u_p3,u_glow;
void main(){vec4 c=texture2D(u_tex,v_uv);if(c.a<.003)discard;float o=1.;
 if(u_occ>0.&&v_m.x>0.&&v_m.y>0.&&v_m.x<1.&&v_m.y<1.){vec4 m=texture2D(u_meta,v_m);
  if(floor(m.b*255.+.5)==3.){float s=(m.r*65280.+m.g*255.)/65535.;o=1.-u_occ*texture2D(u_col,v_m).a*step(s,u_p3);}}
 vec3 rgb=c.rgb*(1.+u_glow);gl_FragColor=vec4(rgb*c.a,c.a)*u_a*o;}"""

    const val PT_VS = """attribute vec2 a_p,a_g;attribute vec3 a_c;attribute vec4 a_m;
uniform float u_p1,u_p2,u_p3,u_p4,u_p5,u_p6,u_d1,u_d2,u_d3,u_d4,u_d5,u_d6,u_t,u_dpr,u_sz,u_sparks,u_hc;
uniform float u_dT0,u_dDur,u_aT0,u_aDur,u_eT0,u_span,u_tgt;uniform vec2 u_jet,u_dir,u_rc;varying vec4 v_c;$XF$NOISE
void main(){float id=a_m.x,s=a_m.y,r1=a_m.z,r2=a_m.w;float S=u_xf.x;vec2 base=a_p*S+u_xf.yz;
 vec4 col=vec4(0.);vec2 pos=base;float size=0.;
 float p=-1.,d=1.,rate=0.,life=1.;vec2 vel=vec2(0.),grav=vec2(0.);vec3 hot=vec3(1.);
 if(id<1.5){p=u_p1;d=u_d1;rate=.12;life=.6;vel=vec2(sign(a_p.x-u_hc)*(160.+300.*r2),-20.-120.*r2);hot=vec3(1.,.95,.85);}
 else if(id<4.5){p=id<2.5?u_p2:id<3.5?u_p3:u_p4;d=id<2.5?u_d2:id<3.5?u_d3:u_d4;rate=.10;life=1.;
   vel=vec2((r2-.5)*120.,-180.-260.*r2);grav=vec2(0.,140.);hot=vec3(1.,.72,.32);}
 else if(id<5.5||id>7.5){p=u_p5;d=u_d5;rate=.16;life=.7;float an=r2*6.2832;vel=vec2(cos(an),sin(an))*(60.+120.*r2)-u_dir*90.;hot=vec3(.85,.96,1.);}
 else{p=u_p6;d=u_d6;rate=.10;life=.65;vel=normalize(a_p-u_rc)*(80.+180.*r2);hot=vec3(.7,.95,1.);}
 if(u_sparks>.5&&r1<rate){float age=(p-s)*d;if(age>0.&&age<life){float k=age/life;
   vec2 w=vec2(sin(age*9.+r2*40.),0.)*18.*k;pos=base+(vel*age+.5*grav*age*age+w)*S;
   size=(1.6+3.2*r2)*(1.-k*.6)*u_sz;col=vec4(mix(hot*1.4,a_c,k*.8),(1.-k)*(1.-k));}}
 float dd=dot(u_jet-a_p,u_dir)/u_span+(vn(a_p*.03)-.5)*.12;float td=u_dT0+(dd+.15)/1.3*u_dDur;
 if(u_t>td){float a2=u_t-td;vec2 pp=vec2(-u_dir.y,u_dir.x);
   vec2 dr=(u_dir*(240.*a2+560.*a2*a2)*(.45+r1)+pp*(r2-.5)*260.*a2+vec2(sin(a2*6.+r1*30.),cos(a2*5.+r2*30.))*16.*a2)*S;
   vec2 p2=base+dr;float k=clamp((u_t-u_aT0-r1*.3)/u_aDur,0.,1.);k=k<.5?16.*k*k*k*k*k:1.-pow(-2.*k+2.,5.)/2.;
   vec2 tg=mix(p2+u_dir*900.*S,a_g,u_tgt);vec2 dv=tg-p2;
   pos=mix(p2,tg,k)+vec2(-dv.y,dv.x)*(r2-.5)*.45*sin(3.14159*k);
   vec3 gc=vec3(.32,1.,.62);col=vec4(mix(a_c,gc,smoothstep(0.,.3,a2))*(1.+.8*(1.-smoothstep(0.,.25,a2))),1.);
   col.rgb*=1.+.9*smoothstep(.85,1.,k);col.a*=1.-smoothstep(u_eT0,u_eT0+.35,u_t);
   size=mix((1.3+1.6*r2)*u_sz,1.4*u_dpr,k);}
 if(size<=0.||col.a<=0.){gl_Position=vec4(2.,2.,0.,1.);gl_PointSize=0.;v_c=vec4(0.);return;}
 vec2 c=pos/u_res*2.-1.;gl_Position=vec4(c.x,-c.y,0.,1.);gl_PointSize=size;v_c=col;}"""
    const val PT_FS = """precision mediump float;varying vec4 v_c;
void main(){vec2 q=gl_PointCoord-.5;float r=dot(q,q)*4.;if(r>1.)discard;float a=exp(-r*2.6)*v_c.a;gl_FragColor=vec4(v_c.rgb*a,a);}"""
}
