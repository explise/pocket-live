package com.pocketharness.live;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import java.util.*;

final class SketchView extends ViewGroup {
    private static final int[] COLORS={0xffb9ebdb,0xffffe3a0,0xffc6e3ff,0xffded6ff,0xffffcdb8,0xfff5d1e0};
    static int colorAt(int index){return COLORS[index%COLORS.length];}
    private final LiveStyle style;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line=new Path();
    private final ArrayList<RectF> dest=new ArrayList<>(),start=new ArrayList<>(),now=new ArrayList<>();
    private Sketch graph=new Sketch();
    private int[] level={},column={};
    private ValueAnimator motion;
    private float progress=1;
    private int previous;
    private int dp(int x){return style.dp(x);}
    private final PathEffect dashes;
    SketchView(Context c,LiveStyle style){
        super(c);this.style=style;setWillNotDraw(false);
        dashes=new DashPathEffect(new float[]{dp(5),dp(5)},0);
        pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
    }
    private final ArrayList<Integer> badges=new ArrayList<>();
    void set(Sketch next,boolean animate){set(next,animate,Collections.emptyList());}
    private Sketch pendingBase;
    private SketchQuery query;
    void highlight(SketchQuery answer){
        if(answer.proposal!=null){
            show(answer.proposal.result,true,Collections.emptyList(),answer.graph,answer.proposalMarks());
            return;
        }
        show(answer.graph,false,answer.choices,null,answer);
    }
    void preview(Sketch base,Sketch next){
        if(next==null){
            if(pendingBase!=null && query==null)set(base,false);
            return;
        }
        if(pendingBase==base && graph.labels.equals(next.labels) && Arrays.deepEquals(graph.links,next.links))return;
        show(next,true,Collections.emptyList(),base);
    }
    void set(Sketch next,boolean animate,List<Integer> choices){
        show(next,animate,choices,null);
    }
    private void show(Sketch next,boolean animate,List<Integer> choices,Sketch base){
        show(next,animate,choices,base,null);
    }
    private void show(Sketch next,boolean animate,List<Integer> choices,Sketch base,SketchQuery answer){
        query=answer;
        pendingBase=base;
        badges.clear();badges.addAll(choices);
        if(motion!=null)motion.cancel();
        previous=getChildCount();
        start.clear();
        for(RectF p:now)start.add(new RectF(p));
        graph=next;level=next.levels();column=next.columns(level);
        removeAllViews();dest.clear();now.clear();
        for(int i=0;i<level.length;i++){
            TextView box=style.label(next.labels.get(i),16,0xff153931);
            box.setTypeface(style.font(true));box.setGravity(Gravity.CENTER);
            box.setPadding(dp(7),dp(10),dp(7),dp(10));
            box.setTextAlignment(TEXT_ALIGNMENT_CENTER);
            box.setMinimumHeight(dp(50));
            box.setTextIsSelectable(false);
            String desc=next.labels.get(i);
            for(int j=0;j<level.length;j++)if(next.links[i][j])desc+=", to "+next.labels.get(j);
            int number=badges.indexOf(i)+1;
            box.setContentDescription(number==0?desc:"Option "+number+", "+desc);
            GradientDrawable fill=style.surface(colorAt(i),16);
            if(base!=null && i>=base.labels.size()){
                fill.setStroke(dp(2),0xff387a6c,dp(5),dp(4));
                box.setContentDescription("Preview, "+desc);
            }else if(number>0)fill.setStroke(dp(2),0xff09674f);
            else fill.setStroke(Math.max(1,dp(1)),0x17112c27);
            if(query!=null && query.boxes.get(i)){
                fill.setStroke(dp(2),0xff08715a);
                box.setContentDescription("Highlighted, "+desc);
                if(base!=null && i>=base.labels.size()){
                    fill.setColor(0xfffff0bd);fill.setStroke(dp(2),0xff925610,dp(6),dp(4));
                    box.setContentDescription("Suggested box, "+desc);
                }else if(query.kind.equals("preview")){
                    if(i==query.focus){
                        fill.setColor(0xfffaf7f1);fill.setStroke(dp(2),0xff965032,dp(5),dp(4));
                        box.setContentDescription("Simulated removal, "+desc);
                    }else if(query.lost.get(i)){
                        fill.setColor(0xffffe4d8);fill.setStroke(dp(2),0xffb74627);
                        box.setContentDescription("Unreachable from inputs, "+desc);
                    }else box.setContentDescription("Still reachable, "+desc);
                }
            }
            box.setBackground(fill);
            addView(box);dest.add(new RectF());now.add(new RectF());
        }
        progress=animate?0:1;
        if(animate){
            motion=ValueAnimator.ofFloat(0,1);motion.setDuration(base==null?340:155);
            motion.setInterpolator(new DecelerateInterpolator());
            motion.addUpdateListener(a->{progress=(float)a.getAnimatedValue();invalidate();});
            motion.start();
        }
        requestLayout();invalidate();
    }
    @Override protected void onDetachedFromWindow(){if(motion!=null)motion.cancel();super.onDetachedFromWindow();}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),y=dp(badges.isEmpty()?8:14),max=0;
        for(int l:level)max=Math.max(l,max);
        for(int l=0;l<=max;l++){
            ArrayList<Integer> row=new ArrayList<>();
            for(int i=0;i<level.length;i++)if(level[i]==l)row.add(i);
            row.sort(Comparator.comparingInt(i->column[i]));
            int per=Math.max(1,Math.min(3,(width-dp(28))/dp(96)));
            for(int offset=0;offset<row.size();offset+=per){
                int count=Math.min(per,row.size()-offset),gap=dp(10);
                int w=Math.min(dp(177),Math.max(1,(width-dp(32)-(count-1)*gap)/count));
                int h=0;
                for(int k=0;k<count;k++){
                    TextView v=(TextView)getChildAt(row.get(offset+k));
                    v.setTextSize(w<dp(115)?14:16);
                    v.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                    h=Math.max(h,v.getMeasuredHeight());
                }
                int x=(width-count*w-(count-1)*gap)/2;
                for(int k=0;k<count;k++){
                    int id=row.get(offset+k);
                    dest.get(id).set(x,y,x+w,y+h);
                    x+=w+gap;
                }
                y+=h+dp(offset+count<row.size()?15:36);
            }
        }
        setMeasuredDimension(width,y);
    }
    @Override protected void onLayout(boolean changed,int x,int y,int r,int b){
        for(int i=0;i<level.length;i++){
            RectF d=dest.get(i);
            getChildAt(i).layout((int)d.left,(int)d.top,(int)d.right,(int)d.bottom);
        }
    }
    // A feedback path and an optional bypass can span the same rows.
    // Use the free margin when both feedback endpoints can reach it.
    private boolean feedbackOnRight(int source,int target){
        if(column[source]!=0 || column[target]!=0)return true;
        int left=0,right=0;
        for(int a=0;a<level.length;a++)for(int b=0;b<level.length;b++){
            if(!graph.links[a][b] || level[b]<=level[a]+1 ||
                level[b]<=level[target] || level[a]>=level[source])continue;
            if(dest.get(a).centerX()+dest.get(b).centerX()>getWidth())right++;else left++;
        }
        return right<=left;
    }
    @Override protected void dispatchDraw(Canvas c){
        for(int i=0;i<level.length;i++){
            RectF d=dest.get(i),v=now.get(i);
            boolean known=i<previous && i<start.size() && !start.get(i).isEmpty();
            float x=0,y=dp(14)*(1-progress);
            if(known){
                RectF a=start.get(i);
                x=(a.centerX()-d.centerX())*(1-progress);y=(a.centerY()-d.centerY())*(1-progress);
            }
            v.set(d);v.offset(x,y);
            View child=getChildAt(i);child.setTranslationX(x);child.setTranslationY(y);boolean muted=query!=null && !query.boxes.isEmpty() && !query.boxes.get(i);
            child.setAlpha((known?1:progress)*(muted?.34f:!badges.isEmpty() && !badges.contains(i)?.48f:1f));
        }
        for(int i=0;i<level.length;i++)for(int j=0;j<level.length;j++)if(graph.links[i][j]){
            RectF a=now.get(i),b=now.get(j);
            boolean reverse=level[j]<=level[i],longLink=level[j]>level[i]+1;
            pen.setColor(reverse?0xff9269a7:0xff447e70);
            if(i>=previous || j>=previous)pen.setAlpha(Math.round(255*progress));
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(dp(2));
            if(query!=null && !query.boxes.isEmpty()){
                if(query.edges[i][j]){pen.setColor(query.lost.get(j)?0xffb74627:0xff08715a);pen.setStrokeWidth(dp(3));}
                else pen.setAlpha(45);
            }
            line.reset();
            float endX=b.centerX(),endY=b.top-dp(3);
            boolean right=reverse && feedbackOnRight(i,j);
            if(reverse || longLink){
                if(longLink)right=dest.get(i).centerX()+dest.get(j).centerX()>getWidth();
                float rail=right?getWidth()-dp(4):dp(4);
                float from=right?a.right:a.left;
                endX=right?b.right+dp(3):b.left-dp(3);endY=b.centerY();
                line.moveTo(from,a.centerY());
                line.cubicTo(rail,a.centerY(),rail,a.centerY(),rail,(a.centerY()+endY)/2);
                line.cubicTo(rail,endY,rail,endY,endX,endY);
            }else{
                float mid=(a.bottom+endY)/2;
                line.moveTo(a.centerX(),a.bottom);
                line.cubicTo(a.centerX(),mid+dp(6),endX,mid-dp(6),endX,endY);
            }
            boolean pending=pendingBase!=null && !pendingBase.links[i][j];
            if(pending)pen.setPathEffect(dashes);
            c.drawPath(line,pen);
            if(pending)pen.setPathEffect(null);
            c.save();c.translate(endX,endY);c.rotate(reverse || longLink?(right?90:-90):0);
            line.reset();line.moveTo(-dp(4),-dp(5));line.lineTo(0,0);line.lineTo(dp(4),-dp(5));c.drawPath(line,pen);c.restore();
        }
        super.dispatchDraw(c);
        if(query!=null && query.kind.equals("circle") && !query.boxes.isEmpty()){
            RectF ring=new RectF(now.get(query.focus));ring.inset(-dp(4),-dp(5));
            pen.setStyle(Paint.Style.STROKE);pen.setColor(0xff1769cf);pen.setStrokeWidth(dp(3));
            c.save();c.rotate(-3,ring.centerX(),ring.centerY());
            c.drawArc(ring,195,372,false,pen);c.restore();
        }
        for(int k=0;k<badges.size();k++){
            RectF r=now.get(badges.get(k));
            float x=r.right-dp(5),y=r.top+dp(3);
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(0xfffbfaf5);c.drawCircle(x,y,dp(15),pen);
            pen.setColor(0xff09674f);c.drawCircle(x,y,dp(13),pen);
            pen.setTextAlign(Paint.Align.CENTER);pen.setTypeface(style.font(true));
            pen.setTextSize(dp(14));pen.setColor(Color.WHITE);
            c.drawText(Integer.toString(k+1),x,y-(pen.ascent()+pen.descent())/2,pen);
        }
    }
}
