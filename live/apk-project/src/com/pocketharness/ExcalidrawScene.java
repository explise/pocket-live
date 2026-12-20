package com.pocketharness.live;

import org.json.*;
import java.util.Locale;
import android.graphics.Paint;

/** A portable scene has no reference to the board, transcript or assistant state. */
final class ExcalidrawScene {
    private static final int H=88;
    private final JSONArray elements=new JSONArray();
    private final int[] x,y;
    private final int width;

    private JSONObject element(String type,String id,double left,double top,double w,double h)throws JSONException{
        int index=elements.length()+1;
        JSONObject item=new JSONObject().put("type",type).put("id",id)
            .put("x",left).put("y",top).put("width",w).put("height",h).put("angle",0)
            .put("strokeColor","#203736").put("backgroundColor","transparent").put("fillStyle","solid")
            .put("strokeWidth",2).put("strokeStyle","solid").put("roughness",0).put("opacity",100)
            .put("seed",index).put("version",1).put("versionNonce",index).put("isDeleted",false)
            .put("groupIds",new JSONArray()).put("boundElements",new JSONArray()).put("locked",false);
        elements.put(item);
        return item;
    }
    private static JSONObject ref(String type,String id)throws JSONException{
        return new JSONObject().put("type",type).put("id",id);
    }
    private static JSONObject binding(int i)throws JSONException{
        return new JSONObject().put("elementId","box"+i).put("focus",0).put("gap",6);
    }
    private static String arrow(int a,int b){return "edge"+a+"-"+b;}
    private ExcalidrawScene(Sketch graph)throws JSONException{
        int n=graph.labels.size();
        int[] ranks=graph.levels(),cols=graph.columns(ranks),count=new int[n];
        x=new int[n];y=new int[n];
        Paint font=new Paint();font.setTextSize(20);
        int w=232;
        for(String label:graph.labels)w=Math.max(w,48+(int)Math.ceil(font.measureText(label)*1.12));
        width=w;
        for(int rank:ranks)count[rank]++;
        int outer=0;
        for(int i=0;i<n;i++){
            int row=ranks[i];
            x[i]=(2*cols[i]+1-count[row])*(width+88)/2;
            y[i]=row*(H+90);
            outer=Math.max(outer,x[i]+width/2);
            JSONArray refs=new JSONArray().put(ref("text","label"+i));
            for(int j=0;j<n;j++){
                if(graph.links[i][j])refs.put(ref("arrow",arrow(i,j)));
                if(graph.links[j][i])refs.put(ref("arrow",arrow(j,i)));
            }
            element("rectangle","box"+i,x[i]-width/2.,y[i]-H/2,width,H)
                .put("roundness",new JSONObject().put("type",3)).put("boundElements",refs)
                .put("backgroundColor",String.format(Locale.US,"#%06x",SketchView.colorAt(i)&0xffffff));
            String label=graph.labels.get(i);
            float tw=font.measureText(label);
            element("text","label"+i,x[i]-tw/2,y[i]-11.5,tw,23)
                .put("containerId","box"+i).put("text",label).put("originalText",label)
                .put("fontFamily",2).put("fontSize",20).put("lineHeight",1.15)
                .put("autoResize",true).put("textAlign","center").put("verticalAlign","middle");
        }
        for(int i=0;i<n;i++)for(int j=0;j<n;j++)if(graph.links[i][j]){
            int delta=ranks[j]-ranks[i];
            if(delta==1)connect(i,j,new int[][]{{x[i],y[i]+50},{x[j],y[j]-50}});
            else if(delta==0){
                int above=y[i]-78;
                connect(i,j,new int[][]{{x[i],y[i]-50},{x[i],above},{x[j],above},{x[j],y[j]-50}});
            }else{
                // Route around intervening rows. Enter exposed sides directly so a
                // returning link cannot hide an adjacent vertical arrowhead.
                int dir=x[i]+x[j]<0?-1:1;
                int side=dir*(outer+=48),sign=Integer.signum(delta);
                java.util.List<int[]> route=new java.util.ArrayList<>();
                int from=y[i],to=y[j];
                if(cols[i]==(dir<0?0:count[ranks[i]]-1)){
                    route.add(new int[]{x[i]+dir*(width/2+6),from});
                }else{
                    from+=sign*72;
                    route.add(new int[]{x[i],y[i]+sign*50});
                    route.add(new int[]{x[i],from});
                }
                boolean exposed=cols[j]==(dir<0?0:count[ranks[j]]-1);
                if(!exposed)to-=sign*72;
                route.add(new int[]{side,from});
                route.add(new int[]{side,to});
                if(exposed)route.add(new int[]{x[j]+dir*(width/2+6),to});
                else{
                    route.add(new int[]{x[j],to});
                    route.add(new int[]{x[j],y[j]-sign*50});
                }
                connect(i,j,route.toArray(new int[0][]));
            }
        }
    }
    private void connect(int a,int b,int[][] path)throws JSONException{
        int sx=path[0][0],sy=path[0][1],left=sx,right=sx,top=sy,bottom=sy;
        JSONArray points=new JSONArray();
        for(int[] p:path){
            left=Math.min(left,p[0]);right=Math.max(right,p[0]);
            top=Math.min(top,p[1]);bottom=Math.max(bottom,p[1]);
            points.put(new JSONArray().put(p[0]-sx).put(p[1]-sy));
        }
        element("arrow",arrow(a,b),sx,sy,right-left,bottom-top)
            .put("points",points).put("strokeColor","#436260").put("endArrowhead","arrow")
            .put("startBinding",binding(a)).put("endBinding",binding(b));
    }
    static byte[] bytes(Sketch graph)throws JSONException{
        return new JSONObject().put("type","excalidraw").put("version",2).put("source","Pocket Live")
            .put("elements",new ExcalidrawScene(graph).elements).put("files",new JSONObject())
            .put("appState",new JSONObject().put("viewBackgroundColor","#fbfaf5"))
            .toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
