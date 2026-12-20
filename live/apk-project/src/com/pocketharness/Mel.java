package com.pocketharness.live;

import java.io.*;

final class Mel {
    private final float[] window=new float[400],re=new float[400],im=new float[400],power=new float[201];
    private final float[] frame=new float[400],cos=new float[400],sin=new float[400],mel=new float[201*80];
    Mel(InputStream filters) throws Exception {
        for(int i=0;i<400;i++){
            double phase=2*Math.PI*i/400;
            cos[i]=(float)Math.cos(phase);
            sin[i]=(float)-Math.sin(phase);
            window[i]=(1-cos[i])/2;
        }
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(filters))){
            for(int j=0;j<mel.length;j++)mel[j]=in.readFloat();
        }
    }
    // Factor the 400-point Fourier transform into length-25 and length-16 transforms.
    private void powerSpectrum(){
        for(int k=0;k<25;k++){
            for(int j=0;j<16;j++){
                float a=0,b=0;
                for(int i=0;i<25;i++){
                    int phase=16*((k*i)%25);
                    float x=frame[i*16+j];
                    a+=x*cos[phase];b+=x*sin[phase];
                }
                re[k*16+j]=a;im[k*16+j]=b;
            }
        }
        for(int k=0;k<=200;k++){
            float a=0,b=0;
            for(int j=0;j<16;j++){
                int phase=(k*j)%400;
                int ix=(k%25)*16+j;
                a+=re[ix]*cos[phase]-im[ix]*sin[phase];
                b+=re[ix]*sin[phase]+im[ix]*cos[phase];
            }
            power[k]=a*a+b*b;
        }
    }
    float[] features(short[] samples){
        float[] result=new float[80*1200];
        java.util.Arrays.fill(result,-10f);
        float peak=-10;
        for(int t=0;t<1200&&t*160<samples.length+200;t++){
            for(int i=0;i<400;i++){
                int p=Math.abs(t*160+i-200);
                frame[i]=p<samples.length?samples[p]*window[i]/32768f:0f;
            }
            powerSpectrum();
            for(int k=0;k<80;k++){
                float sum=0;
                for(int f=0;f<=200;f++)sum+=power[f]*mel[f*80+k];
                float value=(float)Math.log10(Math.max(sum,1e-10f));
                result[k*1200+t]=value;
                peak=Math.max(peak,value);
            }
        }
        for(int i=0;i<result.length;i++)result[i]=(Math.max(peak-8,result[i])+4)/4;
        return result;
    }
}
