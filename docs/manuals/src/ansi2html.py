# Tiny terminal emulator: raw pty bytes -> HTML <pre> with colors. ansi2html.py <in> [title]
import re, sys, html
data = open(sys.argv[1], 'rb').read().decode('utf-8', 'replace')
PAL = {30:'#3b3b3b',31:'#f07178',32:'#a6d189',33:'#e5c07b',34:'#82aaff',35:'#c792ea',36:'#89ddff',37:'#d4d4d4',
       90:'#7a7a7a',91:'#ff8b8b',92:'#b8e6a0',93:'#f2d58c',94:'#9cc4f2',95:'#d6a8f5',96:'#a5e8ff',97:'#ffffff'}
def c256(n):
    if n < 16: return PAL.get(30+n if n<8 else 90+n-8)
    if n < 232:
        n-=16; r,g,b=n//36,(n//6)%6,n%6; f=lambda v:0 if v==0 else 55+v*40
        return '#%02x%02x%02x'%(f(r),f(g),f(b))
    v=8+(n-232)*10; return '#%02x%02x%02x'%(v,v,v)
lines=[[]]; row=0; col=0; st={}
def put(ch):
    global col
    line=lines[row]
    while len(line)<col: line.append((' ',{}))
    if col<len(line): line[col]=(ch,dict(st))
    else: line.append((ch,dict(st)))
    col+=1
i=0
while i<len(data):
    ch=data[i]
    if ch=='\x1b':
        m=re.match(r'\x1b\[([?0-9;]*)([A-Za-z@])',data[i:])
        if m:
            p,cmd=m.group(1),m.group(2); i+=m.end()
            if p.startswith('?'): continue
            args=[int(x) if x else 0 for x in p.split(';')] if p else []
            if cmd=='m':
                if not args: args=[0]
                j=0
                while j<len(args):
                    a=args[j]
                    if a==0: st={}
                    elif a==1: st['b']=1
                    elif a==2: st['dim']=1
                    elif a==3: st['i']=1
                    elif a==4: st['u']=1
                    elif a==22: st.pop('b',None); st.pop('dim',None)
                    elif a==23: st.pop('i',None)
                    elif a==24: st.pop('u',None)
                    elif a==39: st.pop('fg',None)
                    elif a==49: st.pop('bg',None)
                    elif 30<=a<=37 or 90<=a<=97: st['fg']=PAL[a]
                    elif 40<=a<=47: st['bg']=PAL[a-10]
                    elif a in (38,48) and j+1<len(args):
                        key='fg' if a==38 else 'bg'
                        if args[j+1]==5: st[key]=c256(args[j+2]); j+=2
                        elif args[j+1]==2: st[key]='#%02x%02x%02x'%tuple(args[j+2:j+5]); j+=4
                    j+=1
            elif cmd=='K':
                n=args[0] if args else 0
                if n==0: del lines[row][col:]
                elif n==2: lines[row]=[]
            elif cmd=='A': row=max(0,row-(args[0] if args else 1))
            elif cmd=='B':
                row+= (args[0] if args else 1)
                while len(lines)<=row: lines.append([])
            elif cmd=='C': col+=(args[0] if args else 1)
            elif cmd=='D': col=max(0,col-(args[0] if args else 1))
            elif cmd=='G': col=(args[0] if args else 1)-1
            elif cmd=='J':
                del lines[row][col:]; del lines[row+1:]
            continue
        m=re.match(r'\x1b[=>()][0-9A-B]?',data[i:])
        i+= m.end() if m else 2; continue
    i+=1
    if ch=='\r': col=0
    elif ch=='\n':
        row+=1; col=0
        while len(lines)<=row: lines.append([])
    elif ch=='\b': col=max(0,col-1)
    elif ch=='\x07' or ord(ch)<32: pass
    else: put(ch)
while lines and not ''.join(c for c,_ in lines[-1]).strip(): lines.pop()
# drop trailing empty prompt line
if lines and ''.join(c for c,_ in lines[-1]).strip() in ('›',''): lines.pop()
def span(text,s):
    t=html.escape(text)
    css=[]
    if 'fg' in s: css.append('color:'+s['fg'])
    if 'bg' in s: css.append('background:'+s['bg'])
    if s.get('b'): css.append('font-weight:700')
    if s.get('dim'): css.append('opacity:.6')
    if s.get('i'): css.append('font-style:italic')
    if s.get('u'): css.append('text-decoration:underline')
    return f'<span style="{";".join(css)}">{t}</span>' if css else t
out=[]
for line in lines:
    res=''; cur=None; buf=''
    for c,s in line:
        if s!=cur:
            if buf: res+=span(buf,cur or {})
            buf=''; cur=s
        buf+=c
    if buf: res+=span(buf,cur or {})
    out.append(res.rstrip())
print('\n'.join(out))
