package com.pocketharness.live;

/** Per-utterance, in-memory reference for stop-command recognition only.
 * Match the synthesized signal to the microphone, then remove its correlated
 * component. Leave uncorrelated speech and unsupported formats untouched. */
final class ReplyEcho {
    private final short[] reference=new short[16*16000];
    private volatile int count;
    private int rate,previous,source,expected=-1,searched;
    private long phase;
    synchronized void begin(int sampleRate,int encoding,int channels){
        count=source=0;phase=0;
        rate=encoding==2 && channels==1 && sampleRate>=8000 && sampleRate<=48000?sampleRate:0;
    }
    synchronized void append(byte[] chunk){
        if(rate==0)return;
        int n=count;
        for(int i=0;i+1<chunk.length && n<reference.length-1;i+=2){
            int value=(chunk[i]&255)|(chunk[i+1]<<8);
            long end=(long)source++*16000;
            while(phase<=end && n<reference.length){
                reference[n++]=(short)(value+(previous-value)*(end-phase)/16000);
                phase+=rate;
            }
            previous=value;
        }
        count=n;
    }
    // Independent direct-path estimate preserves stop commands obscured
    // by over-suppression in the reflection filter.
    private int directExpected=-1,directSearched;
    private int rawPeak(short[] data,int n,int low,int high,int step,int stride){
        double best=0;int winner=-1;
        for(int start=low;start<=high;start+=step){
            long dot=0,energy=0;
            for(int i=0;i<n;i+=stride){
                int y=reference[start+i];
                dot+=data[i]*y;energy+=y*y;
            }
            if(energy<10000)continue;
            double score=(double)dot*dot/energy;
            if(score>best){best=score;winner=start;}
        }
        return winner;
    }
    void direct(short[] data,int n){
        int max=count-n;
        if(n<320 || max<0)return;
        int guess=directExpected;
        if(directExpected>=0)directExpected+=n;
        int low=guess>=0?Math.max(0,guess-1600):Math.max(0,directSearched-16000);
        int high=Math.min(max,guess>=0?guess+1600:directSearched+1600);
        directSearched+=n;
        if(high<low)return;
        int start=rawPeak(data,n,low,high,3,8);
        if(start<0)return;
        start=rawPeak(data,n,Math.max(0,start-4),Math.min(max,start+4),1,1);
        if(start<0)return;
        long mic=0,ref=0,dot=0;
        for(int i=0;i<n;i++){
            int x=data[i],y=reference[start+i];
            mic+=x*x;ref+=y*y;dot+=x*y;
        }
        // Require strong evidence over a full frame before subtracting anything.
        if(mic==0 || ref==0 || (double)dot*dot<.26*mic*ref)return;
        directExpected=start+n;
        double gain=(double)dot/ref;
        for(int i=0;i<n;i++){
            int residual=(int)Math.round(data[i]-gain*reference[start+i]);
            data[i]=(short)Math.max(-32768,Math.min(32767,residual));
        }
    }

    // First differences reduce the influence of repeated vowel harmonics
    // when measuring the relative delay of secondary paths.
    private int peak(short[] data,int n,int low,int high,int step,int stride){
        double best=0;int winner=-1;
        for(int start=low;start<=high;start+=step){
            long dot=0,energy=0;
            for(int i=1;i<n;i+=stride){
                int y=reference[start+i]-reference[start+i-1];
                dot+=(long)(data[i]-data[i-1])*y;energy+=(long)y*y;
            }
            if(energy<10000)continue;
            double score=(double)dot*dot/energy;
            if(score>best){best=score;winner=start;}
        }
        return winner;
    }
    private double gain;
    private int locked;
    private final int[] delays=new int[4];
    private final double[] weights=new double[4];
    private final int[] hits=new int[4];

    private static void subtract(short[] data,int n,short[] ref,int start,double factor){
        for(int i=0;i<n;i++){
            int residual=(int)Math.round(data[i]-factor*ref[start+i]);
            data[i]=(short)Math.max(-32768,Math.min(32767,residual));
        }
    }
    // A wall produces another, quieter copy at a fairly stable delay. Only
    // retain offsets seen across frames. Never remove an unverified new tap.
    private void reflections(short[] data,int n,int start){
        for(int k=0;k<hits.length;k++){
            if(hits[k]>=2 && start>=delays[k])
                subtract(data,n,reference,start-delays[k],weights[k]);
        }
        if(start<32)return;
        int low=Math.max(0,start-1600),high=start-16;
        int at=peak(data,n,low,high,1,5);
        if(at<0)return;
        at=peak(data,n,Math.max(low,at-3),Math.min(high,at+3),1,1);
        if(at<0)return;
        long mic=0,ref=0,dot=0;
        for(int i=1;i<n;i++){
            long x=data[i]-data[i-1],y=reference[at+i]-reference[at+i-1];
            mic+=x*x;ref+=y*y;dot+=x*y;
        }
        if(ref==0 || mic==0 || (double)dot*dot<.09*mic*ref)return;
        double value=(double)dot/ref;
        if(Math.abs(value)>.6*Math.abs(gain) || Math.abs(value)<.04*Math.abs(gain))return;
        int delay=start-at,slot=0;
        for(int k=0;k<hits.length;k++){
            if(hits[k]>0 && Math.abs(delays[k]-delay)<=1){
                if(hits[k]>=2)return;
                if(weights[k]*value<=0)return;
                delays[k]=delay;weights[k]=(weights[k]+value)*.5;hits[k]++;
                subtract(data,n,reference,at,weights[k]);
                return;
            }
            if(hits[k]<hits[slot])slot=k;
        }
        if(hits[slot]<2){
            delays[slot]=delay;weights[slot]=value;hits[slot]=1;
        }
    }
    private final short[] clean=new short[800];
    private int lost;
    void filter(short[] data,int n,short[] direct){
        if(n>clean.length || n<320)return;
        System.arraycopy(data,0,clean,0,n);
        suppress(clean,n);
        long before=0,after=0,residual=0;
        for(int i=0;i<n;i++){
            before+=data[i]*data[i];
            after+=clean[i]*clean[i];
            residual+=direct[i]*direct[i];
        }
        // A near-perfect direct match can be missed by the reflection tracker.
        // Keep the residual (including quieter user speech) instead of the echo.
        if(residual<.01*before && residual<after){
            System.arraycopy(direct,0,data,0,n);
            return;
        }
        if(after>=before){
            if(locked>=2 && ++lost>=5){
                locked=0;lost=0;
                java.util.Arrays.fill(hits,0);
            }
            return;
        }
        lost=0;
        // Discard strongly echo-dominated frames only in the secondary stream.
        if(after<.16*before && hits[0]>0)java.util.Arrays.fill(data,0,n,(short)0);
        else System.arraycopy(clean,0,data,0,n);
    }
    private void suppress(short[] data,int n){
        int max=count-n;
        if(n<320 || max<0)return;
        int guess=expected;
        if(expected>=0)expected+=n;
        if(locked>=2 && guess>=0 && guess<=max){
            // Avoid realigning the filter to the louder near-end voice.
            subtract(data,n,reference,guess,gain);
            reflections(data,n,guess);
            return;
        }
        int low=guess>=0?Math.max(0,guess-1600):Math.max(0,searched-16000);
        int high=Math.min(max,guess>=0?guess+1600:searched+1600);
        searched+=n;
        if(high<low)return;
        int start=peak(data,n,low,high,2,8);
        if(start<0)return;
        start=peak(data,n,Math.max(0,start-4),Math.min(max,start+4),1,1);
        if(start<0)return;
        long mic=0,ref=0,dot=0;
        for(int i=0;i<n;i++){
            int x=data[i],y=reference[start+i];
            mic+=x*x;ref+=y*y;dot+=x*y;
        }
        if(mic==0 || ref==0 || (double)dot*dot<.26*mic*ref)return;
        double measured=(double)dot/ref;
        if(start==guess && Math.abs(gain-measured)<.4*Math.abs(gain)){
            locked++;gain=.5*(gain+measured);
        }else{
            locked=1;gain=measured;
        }
        expected=start+n;
        subtract(data,n,reference,start,gain);
        reflections(data,n,start);
    }
}
