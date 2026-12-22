import subprocess,re,sys
x=subprocess.run(['adb','shell','dumpsys','window','windows'],capture_output=True,text=True,errors='replace').stdout
for b in re.split(r'\n(?=  Window #)',x):
    if re.match(r'\s*Window #\d+ Window\{[^}]*'+sys.argv[1],b):
        m=re.search(r'(?:mFrame|\bframe)=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]',b)
        if m: print(*m.groups()); sys.exit(0)
sys.exit(1)
