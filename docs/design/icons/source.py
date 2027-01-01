import base64,sys
OUT='/mnt/project-files/dialflow/app-icon/'
HS="M432 379 Q441 379 447 389 L474 436 Q481 450 468 461 Q452 473 452 485 C458 515 500 560 538 573 Q550 574 558 563 Q568 548 582 550 L634 579 Q648 588 641 606 Q622 645 582 645 C510 645 381 520 381 440 Q381 405 415 384 Q424 379 432 379 Z"
BR="M386 214 C470 214 520 282 502 356 C490 408 478 430 500 470 C520 506 528 518 560 536 C598 556 622 540 672 528 C748 512 812 566 812 642 C812 722 744 786 660 784 C430 776 246 592 240 364 C238 280 302 214 386 214 Z"
def S(x):return f'translate(512 512) scale({x}) translate(-512 -512)'
D='''<defs>
<radialGradient id="pap%s"><stop offset="0" stop-color="#fff"/><stop offset=".55" stop-color="#fbfbf6"/><stop offset="1" stop-color="#f1f0ea"/></radialGradient>
<linearGradient id="liq%s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#7fdcaa"/><stop offset=".45" stop-color="#3dbb78"/><stop offset="1" stop-color="#1c8f54"/></linearGradient>
<linearGradient id="dia%s" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#8be6b5"/><stop offset=".5" stop-color="#3fbd7b"/><stop offset="1" stop-color="#178a50"/></linearGradient>
<linearGradient id="glass%s" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".95"/><stop offset="1" stop-color="#dff5e8" stop-opacity=".9"/></linearGradient>
<linearGradient id="deep%s" x1="0" y1="0" x2=".6" y2="1"><stop offset="0" stop-color="#5fd095"/><stop offset="1" stop-color="#14834a"/></linearGradient>
<filter id="sh%s" x="-30%%" y="-30%%" width="160%%" height="170%%"><feDropShadow dx="0" dy="20" stdDeviation="24" flood-color="#0f5a35" flood-opacity=".28"/></filter>
<filter id="bl%s" x="-60%%" y="-60%%" width="220%%" height="220%%"><feGaussianBlur stdDeviation="60"/></filter>
<filter id="b1%s" x="-60%%" y="-60%%" width="220%%" height="220%%"><feGaussianBlur stdDeviation="9"/></filter>
<clipPath id="hc%s"><path d="'''+HS+'''"/></clipPath><clipPath id="bc%s"><path d="'''+BR+'''"/></clipPath><clipPath id="ball%s"><circle cx="512" cy="512" r="318"/></clipPath></defs>'''
def art(n,u):
    d=D.replace('%s',u).replace('%%','%');q=lambda k:f'url(#{k}{u})'
    paper=f'<rect width="1024" height="1024" fill="{q("pap")}"/>'
    bub=lambda l:''.join(f'<circle cx="{x}" cy="{y}" r="{r}" fill="#fff" opacity="{o}"/>' for x,y,r,o in l)
    if n==1: # the same handset, as a glass vessel with liquid
        b=paper+f'<g transform="{S(2.05)}"><g filter="{q("b1")}" opacity=".35"><path d="{HS}" fill="#2aa566" transform="translate(4 12)"/></g><path d="{HS}" fill="{q("glass")}"/><g clip-path="{q("hc")}"><path d="M370 486 C410 468 440 506 490 490 C545 472 590 506 660 484 L660 660 L370 660 Z" fill="{q("liq")}"/><path d="M370 486 C410 468 440 506 490 490 C545 472 590 506 660 484" fill="none" stroke="#fff" stroke-width="5" opacity=".85"/>{bub([(430,540,5,.8),(470,585,4,.7),(520,612,6,.75),(598,590,5,.8),(560,600,3,.7),(446,520,3,.7)])}</g><path d="{HS}" fill="none" stroke="#2ba568" stroke-width="13" stroke-linejoin="round"/><path d="M396 446 C396 418 410 402 428 396" fill="none" stroke="#fff" stroke-width="8" stroke-linecap="round"/></g>'
    if n==2: # glass ball
        b=paper+f'<circle cx="512" cy="540" r="330" fill="#35b574" opacity=".45" filter="{q("bl")}"/><circle cx="512" cy="512" r="330" fill="#fff"/><g clip-path="{q("ball")}"><rect width="1024" height="1024" fill="#c9f0da"/><path d="M180 290 C300 220 400 350 520 290 C640 230 730 320 850 260 L850 860 L180 860 Z" fill="#8fdcb4"/><path d="M180 332 C290 390 400 270 530 332 C650 390 740 280 850 340 L850 860 L180 860 Z" fill="{q("liq")}"/><path d="M180 332 C290 390 400 270 530 332 C650 390 740 280 850 340" fill="none" stroke="#fff" stroke-width="7" opacity=".8"/>{bub([(300,640,13,.5),(352,745,9,.5),(700,690,15,.5),(740,600,8,.5),(520,790,10,.45)])}</g><g transform="translate(0 6) {S(1.42)}"><path d="{HS}" fill="#0f6a3c" opacity=".25" transform="translate(3 9)"/><path d="{HS}" fill="#fff"/></g><circle cx="512" cy="512" r="324" fill="none" stroke="#fff" stroke-width="14"/><circle cx="512" cy="512" r="334" fill="none" stroke="#7cd3a3" stroke-width="5"/><path d="M262 430 A264 264 0 0 1 402 272" fill="none" stroke="#fff" stroke-width="22" stroke-linecap="round" opacity=".95"/>'
    if n in(3,4): # two drops and our bridge make the handset
        bg=paper if n==3 else f'<rect width="1024" height="1024" fill="{q("deep")}"/><path d="M0 640 C180 560 330 720 520 640 C700 560 850 700 1024 610 L1024 1024 L0 1024 Z" fill="#0f7441" opacity=".35"/><path d="M0 640 C180 560 330 720 520 640 C700 560 850 700 1024 610" fill="none" stroke="#fff" stroke-width="5" opacity=".35"/>'
        f1=q('dia') if n==3 else '#fff'
        b=bg+f'<g transform="translate(-14 12) {S(.94 if n==3 else .9)}"><path d="{BR}" fill="{f1}" filter="{q("sh")}"/>'
        if n==3:b+=f'<g clip-path="{q("bc")}"><path d="M200 470 C280 430 330 500 420 462 C520 420 560 560 660 590 C740 612 780 570 840 590 L840 820 L200 820 Z" fill="#0f7c46" opacity=".3"/><path d="M200 470 C280 430 330 500 420 462 C520 420 560 560 660 590 C740 612 780 570 840 590" fill="none" stroke="#fff" stroke-width="6" opacity=".55"/></g><circle cx="384" cy="352" r="76" fill="#fff"/><circle cx="672" cy="650" r="76" fill="#fff" opacity=".95"/><path d="M276 360 C276 300 312 256 366 246" fill="none" stroke="#fff" stroke-width="17" stroke-linecap="round" opacity=".85"/>{bub([(352,540,10,.75),(430,640,13,.7),(520,700,8,.7)])}'
        else:b+=f'<circle cx="384" cy="352" r="72" fill="#35b474"/><circle cx="672" cy="650" r="72" fill="#35b474"/>'
        b+='</g>'
    if n==5:
        import math
        cs=[(127,224,166),(110,214,214),(125,180,251),(150,160,248),(183,156,242),(238,160,200),(255,171,149),(246,205,140)]
        ring=''.join(f'<circle cx="{512+300*math.cos(i*math.pi/12):.0f}" cy="{512+300*math.sin(i*math.pi/12):.0f}" r="120" fill="rgb({",".join(str(round(x+(y-x)*(i/3%1))) for x,y in zip(cs[i//3],cs[(i//3+1)%8]))})"/>' for i in range(24))
    if n==5: # colours of the four directions
        b=paper+f'<g filter="{q("bl")}" opacity=".95">{ring}</g><circle cx="512" cy="512" r="300" fill="#fff" opacity=".72"/><circle cx="512" cy="512" r="300" fill="none" stroke="#fff" stroke-width="12"/><circle cx="512" cy="512" r="388" fill="none" stroke="#fff" stroke-width="6" opacity=".8"/><g transform="{S(1.55)}"><path d="{HS}" fill="{q("dia")}" filter="{q("sh")}"/><path d="M396 446 C396 418 410 402 428 396" fill="none" stroke="#fff" stroke-width="9" stroke-linecap="round" opacity=".85"/></g>'
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" width="100%" height="100%">{d}{b}</svg>'
im='data:image/jpeg;base64,'+base64.b64encode(open('/mnt/project-files/dialflow/concept-gemini/5-app-icon.jpg','rb').read()).decode()
def ic(n,u): return f'<img src="{im}" style="width:152%;margin:-26%;display:block">' if n==0 else art(n,u)
N=['היום','1. כפית הנוזל','2. כדור הזכוכית','3. הגשר','4. הגשר על ירוק','5. טבעת צבעים'];N[1]='1. שפופרת עם נוזל'
for n in range(1,6):open(OUT+f'{n}.svg','w').write(art(n,''))
t=''.join(f'<div class=c><div class=i>{ic(n,"a%d"%n)}</div><p>{N[n]}</p></div>' for n in range(6))
open('big.html','w').write(f'<meta charset=utf-8><style>body{{margin:0;width:1080px;background:#dfe3ea;font-family:sans-serif;direction:rtl}}.g{{display:grid;grid-template-columns:repeat(2,1fr);gap:34px 20px;padding:44px 50px}}.c{{text-align:center}}.i{{width:380px;height:380px;border-radius:110px;overflow:hidden;margin:auto;box-shadow:0 10px 30px rgba(30,40,60,.16)}}p{{font-size:38px;margin:18px 0 0;color:#111827}}</style><div class=g>{t}</div>')
cols=['#4f7df0','#f2b33d','#e2574c','#7b61d9','#2f3a4a','#3aa7c9','#f08a4b','#5b6b7d','#d9487d','#4b9be8','#8a5bd1','#e0a02e']
def home(bg,col,lab):
    o=''
    for n in range(6):
        nb=''.join(f'<div class=k><div class=s style="background:{cols[(n*2+j)%12]}"></div></div>' for j in range(2))
        o+=f'<div class=r>{nb[:len(nb)//2]}<div class=k><div class=s>{ic(n,lab+str(n))}</div><span>{N[n].split(".")[0]}</span></div>{nb[len(nb)//2:]}</div>'
    return f'<div class=h style="background:{bg};color:{col}">{o}</div>'
open('small.html','w').write(f'<meta charset=utf-8><style>body{{margin:0;width:1080px;font-family:sans-serif;direction:rtl;display:flex}}.h{{width:540px;padding:40px 30px;box-sizing:border-box}}.r{{display:flex;justify-content:space-around;margin-bottom:26px;height:186px}}.k{{text-align:center;width:150px;font-size:30px}}.s{{width:140px;height:140px;border-radius:42px;overflow:hidden;margin:0 auto 8px}}</style>{home("linear-gradient(#dbe6f3,#efe3ea)","#111827","l")}{home("linear-gradient(#1b2436,#39294a)","#fff","d")}')
