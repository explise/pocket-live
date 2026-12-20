#include <cairo-ft.h>
#include <algorithm>
#include <cmath>
#include <string>
#include <cstdio>
#include <vector>
using namespace std;
cairo_t*c; cairo_font_face_t*f[4]; double t;
int ink=0x181821, mint=0xa6ffdc,ice=0xf5f5fa,lilac=0xccc1ff,muted=0xaaa8bb;
double sat(double x){return clamp(x,0.,1.);}
double E(double x){x=sat(x);return x*x*(3-2*x);}
double out(double x){return 1-pow(1-sat(x),4);}
double O(double a,double d=.6){return out((t-a)/d);}
void col(int k,double a=1){cairo_set_source_rgba(c,(k>>16)/255.,(k>>8&255)/255.,(k&255)/255.,a);}
void save(double x=0,double y=0,double s=1,double r=0){cairo_save(c);cairo_translate(c,x,y);cairo_scale(c,max(.0001,s),max(.0001,s));cairo_rotate(c,r);}
void end(){cairo_restore(c);}
void path(double x,double y,double w,double h,double r){
 cairo_new_sub_path(c);cairo_arc(c,x+w-r,y+r,r,-M_PI/2,0);cairo_arc(c,x+w-r,y+h-r,r,0,M_PI/2);cairo_arc(c,x+r,y+h-r,r,M_PI/2,M_PI);cairo_arc(c,x+r,y+r,r,M_PI,1.5*M_PI);cairo_close_path(c);}
void box(double x,double y,double w,double h,double r,int k,double a=1){path(x,y,w,h,r);col(k,a);cairo_fill(c);}
void dot(double x,double y,double r,int k,double a=1){col(k,a);cairo_arc(c,x,y,r,0,2*M_PI);cairo_fill(c);}
void edge(double x,double y,double w,double h,double r,int k,double b,double a=1){path(x,y,w,h,r);col(k,a);cairo_set_line_width(c,b);cairo_stroke(c);}
void line(double x,double y,double X,double Y,double b,int k,double a=1){col(k,a);cairo_move_to(c,x,y);cairo_line_to(c,X,Y);cairo_set_line_width(c,b);cairo_stroke(c);}
void text(string s,double x,double y,double z,int k,int font=0,double a=1,bool center=true){
 cairo_set_font_face(c,f[font]);cairo_set_font_size(c,z);cairo_text_extents_t ex;cairo_text_extents(c,s.c_str(),&ex);col(k,a);cairo_move_to(c,x-(center?ex.x_advance*.5:0),y);cairo_show_text(c,s.c_str());}
void label(string s,double x,double y,double z,int k,double start,int font=1,bool center=true){double p=O(start);text(s,x,y+54*(1-p),z,k,font,p,center);}
void logo(double x,double y,double size,int k,double wave=0){
 for(int i=0;i<3;i++){save(x,y+wave*size*.1*sin(8*t-i*1.7),size/1000);if(i==2)cairo_rotate(c,M_PI);cairo_translate(c,-500,-500);
 if(i!=1){cairo_move_to(c,40,500);cairo_curve_to(c,40,373,143,270,270,270);cairo_line_to(c,360,270);cairo_curve_to(c,280,370,310,610,151,697);cairo_curve_to(c,85,657,40,584,40,500);}
 else{cairo_move_to(c,210,800);cairo_curve_to(c,400,710,300,200,550,200);cairo_line_to(c,790,200);cairo_curve_to(c,600,290,700,800,450,800);}
 col(k);cairo_fill(c);end();}}
void shadow(double x,double y,double w,double h,double r){for(int i=2;i<48;i+=4)box(x-i,y-i+22,w+i*2,h+i*2,r+i,0x171128,.018);}
void bg(bool light=false){
 box(-10,-10,1940,1100,0,light?0xe4e5f4:0x0d1018);
 for(int i=0;i<3;i++){
 double x=960+950*cos(t*.33+i*2.2),y=540+540*sin(t*.45+i*2);
 auto p=cairo_pattern_create_radial(x,y,0,x,y,1150);int k=i==1?0x9380fd:i==2?0x61ecbd:0xf9f3dc;
 cairo_pattern_add_color_stop_rgba(p,0,(k>>16)/255.,(k>>8&255)/255.,(k&255)/255.,light?.53:.19);cairo_pattern_add_color_stop_rgba(p,1,(k>>16)/255.,(k>>8&255)/255.,(k&255)/255.,0);cairo_set_source(c,p);cairo_paint(c);cairo_pattern_destroy(p);}
}
void ribbon(double h){
 for(int i=0;i<102;i++){
 double u=i/102.;col(i<54?mint:lilac,.1+.36*pow(sin(u*M_PI*2),6));cairo_set_line_width(c,1.44);
 for(int j=0;j<=160;j++){double x=j/80.-1,y=h*(.26+.74*exp(-x*x*4))*sin(x*5+u*4+t*3.2)*cos(x*2-t*1.8+u*2)+80*x;
 cairo_line_to(c,960+x*980,540+y);}
 cairo_stroke(c);}}
void pill(double x,double y,double s,double amp=1){
 save(x,y,s);shadow(-260,-65,520,130,65);box(-260,-65,520,130,65,ink);
 logo(-177,0,79,mint,amp);
 for(int i=-14;i<=14;i++){double h=7+amp*(24+21*sin(i*.92+t*16))*(1-pow(i/15.,2))*(1+.49*sin(4*t-i*.4));box(16+i*10,-h*.5,5.7,h,2.85,mint);}
 line(190,-10,210,10,4,ice);line(210,-10,190,10,4,ice);end();}
void phone(double x,double y,double s,double r){
 save(x,y,s,r);shadow(-334,-660,668,1320,84);box(-336,-662,672,1324,86,0x595966);edge(-332,-658,664,1316,82,ice,3);box(-328,-654,656,1308,80,0x08090b);path(-313,-639,626,1278,66);cairo_clip(c);box(-316,-643,632,1290,0,ice);}
void status(){text("5:04",-228,-584,22,ink,1);dot(0,-594,15,0x0b0b10);box(212,-605,44,21,7,ink);box(257,-599,4,9,2,ink);for(int i=0;i<4;i++)box(164+i*10,-587-5*i,6,6+i*5,2,ink);}
void message(double a){
 status();dot(-215,-506,33,lilac);text("LM",-215,-498,23,ink,1);
 text("Lucía Martín",-163,-496,30,ink,1,1,false);line(-310,-440,310,-440,2,0xe5e4ec);
 box(-104,-380,387,82,36,lilac);text("¿Nos vemos esta tarde?",90,-329,29,ink);
 double p=O(2.16); if(p<.01)return;
 save(-5,-186+80*(1-p),.86+.14*p);
 box(-273,-72,529,144,36,0xffffff);text("¿Te viene bien a las siete",-247,-14,34,ink,0,1,false);text("en el café de siempre?",-247,31,34,ink,0,1,false);
 edge(-273,-72,529,144,36,0x8770de,3,a);end();}
void reply(bool draft){
 double p=O(draft?10.95:7.95,.56);save(0,160+130*(1-p),.93+.07*p);
 shadow(-289,-200,578,400,47);box(-289,-200,578,400,47,ink);logo(-231,-141,50,mint,.2);
 text(draft?"English  →  Spanish":"Spanish  →  English",-187,-131,26,lilac,1,1,false);
 if(!draft){text("Does seven at our usual",-249,-47,39,ice,1,1,false);text("café work for you?",-249,2,39,ice,1,1,false);
 box(-249,64,484,87,42,0x383844);text("Can we do 7:30 instead?",-7,118,31,mint,1);}
 else{text("¿Podemos quedar mejor",-249,-47,39,ice,1,1,false);text("a las siete y media?",-249,2,39,ice,1,1,false);
 box(-249,64,255,87,42,mint);text("Insert draft",-122,118,31,ink,1);}
 end();}
void mapview(){
 save(965,530,1+.8*(1-O(16,1.2))+.02*(t-16),-.18+.03*(t-16));
 box(-2000,-1700,4000,3400,0,0xe6e5de);
 for(int i=-9;i<=9;i++)for(int j=-6;j<=6;j++){
 int k=abs(23*i+47*j+13*i*j);
 double x=i*181,y=j*132;
 box(x+7,y+7,167,118,11,k%8==0?0xb4d8b8:0xd4d2cc);
 if(k%8!=0)for(int m=0;m<3;m++)box(x+14+m*53,y+15,44,70+k%30,4,0xdddbd6);}
 for(int w:{100,70}){cairo_move_to(c,-1600,250);cairo_curve_to(c,-200,900,20,-350,1600,-90);cairo_set_line_width(c,w);col(w==100?0xf6f5ef:0x91cce7);cairo_stroke(c);}
 for(int i=-8;i<9;i++){line(-1700,132*i,1700,132*i,13,0xfffdfa);line(i*181,-1200,i*181,1200,13,0xfffdfa);}
 double pts[][2]={{-543,132},{-181,132},{-181,0},{362,0},{362,-264},{543,-264}};
 double p=E((t-16.12)/1.89)*5;
 for(int i=0;i<5&&i<p;i++){double q=sat(p-i),x=pts[i][0],y=pts[i][1];line(x,y,x+q*(pts[i+1][0]-x),y+q*(pts[i+1][1]-y),19,0x5a46ca);}
 dot(-543,132,55+15*sin(t*6),0x6c4eff,.2);dot(-543,132,27,ice);dot(-543,132,20,0x5a46ca);
 save(543,-264,.001+O(17.55));dot(0,0,25,ink);dot(0,0,12,mint);
 box(-148,-127,296,93,46,ink);text("Café  ·  7:30",0,-66,38,ice,1);end();end();
 double a=O(17.82);
 save(960,834+(1-a)*450);shadow(-425,-96,850,192,88);box(-425,-96,850,192,88,ink);logo(-305,0,118,mint);text("Leave by 7:12",-186,5,65,ice,1,1,false);text("18 min walk",-184,53,33,mint,0,1,false);end();}
void title(string a,string b,double start){
 bg();save(960,540,1+.023*(t-start));label(a,0,-52,110,ice,start,0);label(b,0,119,152,mint,start+.24,2);end();pill(960,856+140*(1-O(start)),.85);}
void render(){
 cairo_set_line_cap(c,CAIRO_LINE_CAP_ROUND);
 if(t<2){bg();ribbon(65+225*O(0,1.25)+850*E((t-1.57)/.48));dot(960,540,150*O(0)+1400*E((t-1.65)/.5),ink);logo(960,540,216*O(0)+2900*E((t-1.65)/.5),mint,.85);}
 else if(t<5){bg(true);double a=O(2,.9),b=E((t-4.57)/.43);
 phone(960,707+145*(1-a),1.04+.23*a+.07*(t-2)+b*1.35,-.075+.035*a);message(O(3.15));pill(0,110+690*(1-O(3.4)),.91);end();}
 else if(t<8){title("What did","she say?",5);}
 else if(t<14){
 bg(true);bool draft=t>=11;double s=draft?11:8,a=O(s,.8);
 double x=draft?555:1370;
 phone(x+(draft?-1:1)*(1-a)*540,547,1.09+.025*(t-s),draft?-.047:.047);message(1);reply(draft);end();
 save(draft?985:125,540);label(draft?"Reply in":"Read it",-2,-29,108,ink,s+.04,0,false);label(draft?"Spanish.":"in English.",0,119,135,ink,s+.17,2,false);end();
 double q=E((t-s-2.24)/.4);
 if(q>0){double xx=x+(draft?-128:-18);dot(xx,837,q*65,0x8271ce,.25*(1-q));dot(xx,837,q*35,ink,.38*(1-q));}
 }
 else if(t<16)title("When should","I leave?",14);
 else if(t<20)mapview();
 else if(t<22)title("Remind me","5 minutes before.",20);
 else if(t<25){
 bg(true);save(960,510,1+.03*(t-22));double a=O(22,.7);
 save(0,(1-a)*650,.8+.2*a);shadow(-489,-255,978,510,82);box(-489,-255,978,510,82,ink);
 logo(-371,-159,98,mint,.2);text("Reminder",-284,-141,49,ice,1,1,false);
 text("7:07",-102,79,228,ice,1);text("PM",206,76,65,mint,1);
 text("Leave for the café in 5 minutes",0,183,48,ice);
 double p=O(22.42);dot(380,-157,49*p,mint);if(p>.5){line(359,-156,373,-142,7,ink);line(373,-142,401,-172,7,ink);}
 end();end();}
 else if(t<27.5){bg();ribbon(300-140*O(25,1.1));box(0,0,1920,1080,0,ink,.54);label("See you",960,505,132,ice,25.15,0);label("at seven thirty.",960,708,186,mint,25.49,2);}
 else{bg();double a=O(27.5,.7);save(960,530,1+.016*(t-27.5));logo(-427*a,0,235,mint,1-a);text("Pocket Live",135,50,143,ice,1,a);end();label("Android assistant   /   Concept film",960,962,32,ice,27.92,0);box(0,0,1920,1080,0,0x090b12,E((t-29.62)/.38));}
 double cut=0;for(double s:{5.,8.,11.,14.,16.,20.,22.,25.,27.5})cut=max(cut,1-abs(t-s)/.12);if(cut>0)box(0,0,1920,1080,0,ice,.14*cut);
}
int main(int argc,char**argv){
 FT_Library lib;FT_Init_FreeType(&lib);
 int j=0;for(auto name:{"body","strong","display","jbmono"}){FT_Face face;if(FT_New_Face(lib,(string("../../../live/apk-project/res/font/")+name+".ttf").c_str(),0,&face))return 2;f[j++]=cairo_ft_font_face_create_for_ft_face(face,0);}
 int W=atoi(argv[1]),H=W*9/16,rate=atoi(argv[2]);auto surf=cairo_image_surface_create(CAIRO_FORMAT_RGB24,W,H);c=cairo_create(surf);cairo_scale(c,W/1920.,W/1920.);
 cairo_font_options_t* opts=cairo_font_options_create();cairo_font_options_set_hint_metrics(opts,CAIRO_HINT_METRICS_OFF);cairo_font_options_set_hint_style(opts,CAIRO_HINT_STYLE_NONE);cairo_set_font_options(c,opts);
 for(int n=0;n<30*rate;n++){t=n/(double)rate;render();cairo_surface_flush(surf);if(cairo_status(c))return 4;fwrite(cairo_image_surface_get_data(surf),4,W*H,stdout);}
}
