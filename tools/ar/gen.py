import importlib.util,json,re
pairs=[]; frags=[]
for n in ['t1','t2','t3','t4','t5']:
    sp=importlib.util.spec_from_file_location(n,f'{n}.py'); m=importlib.util.module_from_spec(sp); sp.loader.exec_module(m)
    pairs+=m.T
    if hasattr(m,'F'): frags+=m.F
def k(s): return s.replace('"','\\"').replace('$','\\$')
seen={}
for a,b in pairs: seen[a]=b
# check coverage against extracted UI strings
ui=set(open('/tmp/ui_strings.txt').read().split('\n'))
missing=[s for s in ui if s not in seen]
open('missing.txt','w').write('\n'.join(sorted(missing)))
items=list(seen.items())
chunks=[items[i:i+90] for i in range(0,len(items),90)]
out=['package com.mishkat.salahwidget','','// Arabic for the app\'s text. Generated from tools/ar/*.py; edit the lists there.','internal object ArText {']
for i,c in enumerate(chunks):
    out.append(f'    private fun p{i}(m: HashMap<String, String>) {{')
    for a,b in c: out.append(f'        m["{k(a)}"] = "{k(b)}"')
    out.append('    }')
out.append('    val EXACT: HashMap<String, String> = HashMap<String, String>(1200).also { m -> '+'; '.join(f'p{i}(m)' for i in range(len(chunks)))+' }')
fr=sorted(dict(frags).items(),key=lambda x:-len(x[0]))
out.append('    /** Words and phrases replaced inside longer text (sources, dates, times), longest first. */')
out.append('    val FRAGMENTS: List<Pair<String, String>> = listOf(')
for a,b in fr: out.append(f'        "{k(a)}" to "{k(b)}",')
out.append('    )')
out.append('}')
open('ArText.kt','w').write('\n'.join(out)+'\n')
print(len(seen),'pairs;',len(fr),'fragments; missing',len(missing))
