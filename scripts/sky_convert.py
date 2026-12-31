"""Usage: convert.py RAW_gbrpf32le_4096x2048 OUT_light.hdr OUT_sky.ppm"""
import sys, array, math
W,H=4096,2048; n=W*H
a=array.array('f'); a.frombytes(open(sys.argv[1],'rb').read())
G,B,R=a[0:n],a[n:2*n],a[2*n:3*n]
# 1) 4x4 box downsample to 1024x512, written as flat (uncompressed) Radiance RGBE.
w,h=W//4,H//4
def rgbe(r,g,b):
    m=max(r,g,b)
    if m<1e-32: return b'\0\0\0\0'
    f,e=math.frexp(m); s=f*256.0/m
    return bytes((int(r*s),int(g*s),int(b*s),e+128))
out=bytearray()
for y in range(h):
    for x in range(w):
        sr=sg=sb=0.0
        for dy in range(4):
            base=(y*4+dy)*W+x*4
            for dx in range(4):
                i=base+dx; sr+=R[i]; sg+=G[i]; sb+=B[i]
        out+=rgbe(sr/16,sg/16,sb/16)
with open(sys.argv[2],'wb') as f:
    f.write(b"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y %d +X %d\n"%(h,w)); f.write(out)
# 2) Tone-map the full image for the visible sky: exposure from the median sky luminance, Reinhard, sRGB.
sample=sorted(0.2126*R[i]+0.7152*G[i]+0.0722*B[i] for i in range(0,(H//2)*W,97))
med=sample[len(sample)//2]; k=0.45/med   # median upper-hemisphere luminance -> 0.45 before the curve
print("median sky L=%.4f exposure=%.3f"%(med,k))
def tm(v):
    v*=k; v=v/(1+v*0.35)
    v=min(1.0,max(0.0,v))
    return int(255*(12.92*v if v<=0.0031308 else 1.055*v**(1/2.4)-0.055)+0.5)
px=bytearray(n*3)
for i in range(n):
    px[3*i]=tm(R[i]); px[3*i+1]=tm(G[i]); px[3*i+2]=tm(B[i])
with open(sys.argv[3],'wb') as f:
    f.write(b"P6\n%d %d\n255\n"%(W,H)); f.write(px)
