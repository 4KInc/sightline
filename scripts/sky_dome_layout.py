"""dome.py IN.ppm(4096x2048 equirect) OUT.ppm SUN_U SUN_HEADING_DEG
Re-lays an equirect sky for the SDK sphere: image x runs up from the nadir (x=0) to the zenith,
image y runs around the horizon with v = 0.25 at north and v falling as the compass heading grows."""
import sys
src=open(sys.argv[1],'rb').read()
hdr_end=src.index(b'255\n')+4; W,H=4096,2048; px=src[hdr_end:]
su=float(sys.argv[3]); sh=float(sys.argv[4])
off=su+0.25-sh/360.0
W2,H2=H,W   # out: 2048 wide (elevation), 4096 tall (azimuth)
out=bytearray(W2*H2*3)
for yo in range(H2):
    ue=(off-(yo+0.5)/H2)%1.0; xe=min(W-1,int(ue*W))
    base=yo*W2*3
    for xo in range(W2):
        ye=H-1-xo; i=(ye*W+xe)*3
        out[base+3*xo:base+3*xo+3]=px[i:i+3]
open(sys.argv[2],'wb').write(b"P6\n%d %d\n255\n"%(W2,H2)+bytes(out))
