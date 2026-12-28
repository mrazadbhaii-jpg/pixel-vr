package com.pixelnest.pixelvr;
import android.Manifest;import android.app.Activity;import android.content.*;import android.content.pm.PackageManager;
import android.graphics.*;import android.hardware.Sensor;import android.hardware.SensorEvent;import android.hardware.SensorEventListener;import android.hardware.SensorManager;import android.widget.FrameLayout;import android.net.Uri;import android.os.Bundle;
import android.view.*;import java.text.SimpleDateFormat;import java.util.*;
@SuppressWarnings("deprecation")
public class MainActivity extends Activity implements SensorEventListener{
 VrView vr;android.hardware.Camera cam;SurfaceView preview;SensorManager sm;Sensor gyro;
 protected void onCreate(Bundle b){super.onCreate(b);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  FrameLayout root=new FrameLayout(this);vr=new VrView(this);root.addView(vr);
  preview=new SurfaceView(this);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(220,300,Gravity.TOP|Gravity.END);
  lp.setMargins(0,18,18,0);preview.setLayoutParams(lp);preview.setAlpha(0.92f);root.addView(preview);
  setContentView(root);
  sm=(SensorManager)getSystemService(SENSOR_SERVICE);if(sm!=null)gyro=sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},7);
  else startCamera();
 }
 public void onRequestPermissionsResult(int r,String[]p,int[]g){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)startCamera();}
 void startCamera(){try{int id=0;for(int i=0;i<android.hardware.Camera.getNumberOfCameras();i++){android.hardware.Camera.CameraInfo ci=new android.hardware.Camera.CameraInfo();android.hardware.Camera.getCameraInfo(i,ci);if(ci.facing==android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT)id=i;}
  cam=android.hardware.Camera.open(id);android.hardware.Camera.Parameters pr=cam.getParameters();android.hardware.Camera.Size best=null;
  for(android.hardware.Camera.Size s:pr.getSupportedPreviewSizes())if(s.width<=640&&(best==null||s.width>best.width))best=s;
  if(best!=null)pr.setPreviewSize(best.width,best.height);cam.setParameters(pr);cam.setDisplayOrientation(90);
  preview.getHolder().addCallback(new SurfaceHolder.Callback(){
   public void surfaceCreated(SurfaceHolder h){try{if(cam!=null){cam.setPreviewDisplay(h);cam.setPreviewCallback((data,c)->vr.analyze(data,c.getParameters().getPreviewSize()));cam.startPreview();}}catch(Exception e){}}
   public void surfaceChanged(SurfaceHolder h,int f,int w,int hh){}
   public void surfaceDestroyed(SurfaceHolder h){try{if(cam!=null)cam.stopPreview();}catch(Exception e){}}});
 }catch(Exception e){vr.camMsg="Camera off - touch mode";}}
 protected void onResume(){super.onResume();if(sm!=null&&gyro!=null)sm.registerListener(this,gyro,SensorManager.SENSOR_DELAY_GAME);vr.running=true;vr.post(()->vr.loop());}
 protected void onPause(){super.onPause();if(sm!=null)sm.unregisterListener(this);vr.running=false;
  getSharedPreferences("vr",0).edit().putString("note",vr.note).putInt("env",vr.env).apply();}
 protected void onDestroy(){try{if(cam!=null){cam.setPreviewCallback(null);cam.release();}}catch(Exception e){}super.onDestroy();}
 public void onSensorChanged(SensorEvent e){float[]m=new float[9],o=new float[3];SensorManager.getRotationMatrixFromVector(m,e.values);SensorManager.getOrientation(m,o);
  vr.gyroX=o[0]*60f;vr.gyroY=o[1]*40f;}
 public void onAccuracyChanged(Sensor s,int a){}

 class Btn{RectF r;String id,label;Btn(float x,float y,float w,float h,String i,String l){r=new RectF(x,y,x+w,y+h);id=i;label=l;}}
 class Block{float x,y,v;int c;String ch;Block(float x,int c,String ch){this.x=x;y=-60;v=3+new Random().nextFloat()*3;this.c=c;this.ch=ch;}}

 class VrView extends View{
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);ArrayList<Btn>btns=new ArrayList<>();ArrayList<Block>blocks=new ArrayList<>();
  int env=4,panel=0; //0 home 1 calc 2 notes 3 search 4 game 5 cinema
  boolean stereo=false,running=true,playing=true;int clip=0;float lookX,lookY,gyroX,gyroY,wx,wy;
  float handX=-1,handY=-1,handArea=0,baseArea=0;long dwellStart=0;String dwellId="",camMsg="Hand: show hand to camera";
  String calc="0",note="",query="";double acc=0;String op="";
  int score=0,lives=3;long lastSpawn=0,frame=0;float downX,downY,lastTX,lastTY;boolean grabbing=false;float grabDX,grabDY;
  Random rnd=new Random();
  void loop(){if(running){frame++;update();invalidate();postDelayed(()->loop(),33);}}
  VrView(Context c){super(c);setBackgroundColor(Color.BLACK);env=getSharedPreferences("vr",0).getInt("env",4);note=getSharedPreferences("vr",0).getString("note","");}
  void analyze(byte[]d,android.hardware.Camera.Size s){if(d==null||s==null||frame%2!=0)return;int W=s.width,H=s.height;
   long sx=0,sy=0,n=0;int step=6;
   for(int y=0;y<H;y+=step)for(int x=0;x<W;x+=step){int yi=y*W+x;int Y=d[yi]&255;
    int uv=W*H+(y/2)*W+(x&~1);if(uv+1>=d.length)continue;int V=(d[uv]&255)-128,U=(d[uv+1]&255)-128;
    int R=(int)(Y+1.402*V),G=(int)(Y-0.344*U-0.714*V),B=(int)(Y+1.772*U);
    if(R>95&&G>40&&B>20&&R>G&&R>B&&(R-Math.min(G,B))>25&&Math.abs(R-G)>15){sx+=x;sy+=y;n++;}}
   if(n>40){float cx=1f-(sx/(float)n)/W,cy=(sy/(float)n)/H; // mirror front cam
    if(handX<0){handX=cx;handY=cy;}handX=handX*0.65f+cx*0.35f;handY=handY*0.65f+cy*0.35f;
    handArea=n;if(baseArea==0)baseArea=n;baseArea=baseArea*0.995f+n*0.005f;
    camMsg="Hand tracked - hold on button / bring hand close = pinch grab";
   }else camMsg="Hand: show hand to camera (touch also works)";}
  void update(){
   // pinch grab: hand much closer (area >1.7x base) grabs window, move hand drags it
   boolean pinch=handX>=0&&baseArea>0&&handArea>baseArea*1.7f;
   if(pinch&&!grabbing){grabbing=true;grabDX=handX*getWidth()-wx;grabDY=handY*getHeight()-wy;}
   if(pinch&&grabbing){wx=clamp(handX*getWidth()-grabDX,-260,260);wy=clamp(handY*getHeight()-grabDY,-160,160);}
   if(!pinch&&grabbing)grabbing=false;
   if(panel==4){long now=System.currentTimeMillis();
    if(now-lastSpawn>900){lastSpawn=now;blocks.add(new Block(80+rnd.nextFloat()*Math.max(200,getWidth()-160),new int[]{0xFF00E5FF,0xFFFF2D78,0xFFFFC400,0xFF69F0AE}[rnd.nextInt(4)],"ABCDXYZ★".substring(rnd.nextInt(8),rnd.nextInt(8)+1)));}
    Iterator<Block>it=blocks.iterator();while(it.hasNext()){Block bl=it.next();bl.y+=bl.v;
     if(bl.y>getHeight()-40){it.remove();lives--;if(lives<=0){lives=3;score=0;blocks.clear();}}}
    // hand slash
    if(handX>=0)slash(handX*getWidth(),handY*getHeight());
   }
  }
  float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}
  void slash(float x,float y){Iterator<Block>it=blocks.iterator();while(it.hasNext()){Block bl=it.next();
   if(Math.hypot(bl.x-x,bl.y-y)<70){it.remove();score+=10;}}}
  protected void onDraw(Canvas c){super.onDraw(c);btns.clear();
   if(stereo){int w=getWidth()/2;c.save();c.clipRect(0,0,w,getHeight());c.translate(0,0);c.scale(0.5f,1f);scene(c,getWidth(),getHeight());c.restore();
    c.save();c.clipRect(w,0,getWidth(),getHeight());c.translate(w,0);c.scale(0.5f,1f);scene(c,getWidth(),getHeight());c.restore();
    p.setColor(0xFF222222);c.drawRect(w-2,0,w+2,getHeight(),p);
   }else scene(c,getWidth(),getHeight());
   // hand cursor + dwell
   if(handX>=0){float hx=handX*getWidth(),hy=handY*getHeight();
    Btn hov=null;for(Btn b:btns)if(b.r.contains(hx,hy))hov=b;
    if(hov!=null&&!grabbing){if(!hov.id.equals(dwellId)){dwellId=hov.id;dwellStart=System.currentTimeMillis();}
     float pr=Math.min(1,(System.currentTimeMillis()-dwellStart)/900f);
     p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(6);p.setColor(0xFFFF2D20);
     c.drawArc(new RectF(hx-34,hy-34,hx+34,hy+34),-90,360*pr,false,p);p.setStyle(Paint.Style.FILL);
     if(pr>=1){dwellId="";dwellStart=System.currentTimeMillis()+600;action(hov.id);}}
    else dwellId="";
    p.setColor(grabbing?0xFFFF2D20:0xFF00E5FF);c.drawCircle(hx,hy,grabbing?20:14,p);
    p.setColor(0xAAFFFFFF);c.drawCircle(hx,hy,5,p);
    if(grabbing)text(c,"PINCH GRAB",hx,hy-46,26,0xFFFF2D20,true);}
  }
  void scene(Canvas c,int W,int H){float ox=lookX+gyroX,oy=lookY+gyroY;drawEnv(c,W,H,ox,oy);
   // top bar
   glass(c,24,20,W-300,64);text(c,"PIXEL VR",44,62,34,Color.WHITE,false);
   text(c,new SimpleDateFormat("hh:mm a",Locale.ENGLISH).format(new Date()),250,62,28,0xFFB0BEC5,false);
   btn(c,W-560,28,120,48,"stereo",stereo?"2D":"STEREO");btn(c,W-420,28,120,48,"env","ENV ▸");
   text(c,camMsg,44,112,24,0xCCFFFFFF,false);
   if(panel==0)home(c,W,H);else if(panel==1)calcPanel(c,W,H);else if(panel==2)keyboard(c,W,H,false);
   else if(panel==3)keyboard(c,W,H,true);else if(panel==4)game(c,W,H);else cinema(c,W,H);
   // dock
   String[][]dock={{"home","HOME"},{"calc","CALC"},{"notes","NOTES"},{"search","SEARCH"},{"cinema","CINEMA"},{"game","GAME"}};
   float dw=Math.min(150,(W-80)/6f),x0=(W-dw*6-50)/2;
   for(int i=0;i<6;i++)btn(c,x0+i*(dw+10),H-92,dw,64,dock[i][0],dock[i][1]);
  }
  void home(Canvas c,int W,int H){float pw=Math.min(860,W-120),ph=330,x=(W-pw)/2+wx,y=150+wy;
   glass(c,x,y,pw,ph);text(c,"Floating Apps",x+36,y+62,40,Color.WHITE,false);
   text(c,"Pinch-grab this window: hand close to camera, move hand",x+36,y+104,25,0xFFB0BEC5,false);
   String[][]apps={{"calc","Calculator"},{"notes","Notes"},{"search","Search"},{"cinema","Cinema Hall"},{"game","Beat Slice"},{"env","Environment"}};
   for(int i=0;i<6;i++){float bx=x+36+(i%3)*((pw-72)/3),by=y+140+(i/3)*92;
    btn(c,bx,by,(pw-96)/3,76,apps[i][0],apps[i][1]);}}
  void calcPanel(Canvas c,int W,int H){float pw=520,ph=430,x=(W-pw)/2+wx,y=130+wy;glass(c,x,y,pw,ph);
   text(c,calc,x+pw-36,y+70,52,Color.WHITE,true);
   String[]ks={"7","8","9","/","4","5","6","*","1","2","3","-","0","C","=","+"};
   for(int i=0;i<16;i++)btn(c,x+28+(i%4)*118,y+100+(i/4)*76,104,62,"k"+ks[i],ks[i]);}
  void keyboard(Canvas c,int W,int H,boolean search){float pw=Math.min(980,W-100),x=(W-pw)/2+wx,y=140+wy;glass(c,x,y,pw,360);
   text(c,search?"Search":"Notes",(float)x+34,y+56,36,Color.WHITE,false);
   text(c,search?query+"|":note+"|",x+34,y+112,32,0xFF00E5FF,false);
   String[]rows={"QWERTYUIOP","ASDFGHJKL","ZXCVBNM"};
   for(int r=0;r<3;r++)for(int i=0;i<rows[r].length();i++)
    btn(c,x+34+i*((pw-68)/10),y+140+r*62,(pw-68)/10-8,50,"t"+rows[r].charAt(i),""+rows[r].charAt(i));
   btn(c,x+34,y+326,180,44,"bsp","⌫");btn(c,x+230,y+326,260,44,"space","SPACE");
   if(search)btn(c,x+pw-220,y+326,186,44,"go","GO →");}
  void game(Canvas c,int W,int H){text(c,"BEAT SLICE  Score "+score+"   Lives "+lives,44,160,38,Color.WHITE,false);
   text(c,"Slash blocks with hand / finger swipe",44,200,26,0xFFB0BEC5,false);
   for(Block bl:blocks){p.setColor(bl.c);c.drawRoundRect(new RectF(bl.x-42,bl.y-42,bl.x+42,bl.y+42),18,18,p);
    text(c,bl.ch,bl.x,bl.y+16,42,Color.BLACK,true);}}
  void cinema(Canvas c,int W,int H){
   // curved screen: arc-ish trapezoid with animated clip inside
   float sw=Math.min(980,W-160),sh=sw*0.52f,x=(W-sw)/2+wx,y=130+wy;
   Path path=new Path();path.moveTo(x,y+26);path.quadTo(x+sw/2,y-34,x+sw,y+26);
   path.lineTo(x+sw-26,y+sh);path.quadTo(x+sw/2,y+sh+34,x+26,y+sh);path.close();
   c.save();c.clipPath(path);
   long t=playing?frame:0;
   if(clip==0){ // nature
    grad(c,x,y,sw,sh,0xFF87CEEB,0xFFE8F5E9);p.setColor(0xFFFFD54F);c.drawCircle(x+sw*0.8f,y+80,44,p);
    p.setColor(0xFF2E7D32);for(int i=0;i<7;i++){float tx=x+((i*190+(t*2)%190))%sw;c.drawCircle(tx,y+sh-70,58,p);c.drawRect(tx-8,y+sh-70,tx+8,y+sh,p);}
    p.setColor(0xAAFFFFFF);for(int i=0;i<4;i++)c.drawOval(new RectF(x+((i*300+t)%(int)sw),y+40+i*26,x+((i*300+t)%(int)sw)+150,y+78+i*26),p);
   }else if(clip==1){ // city night
    grad(c,x,y,sw,sh,0xFF0D1B3E,0xFF311B92);p.setColor(0xFFFFF9C4);c.drawCircle(x+sw*0.85f,y+70,32,p);
    for(int i=0;i<12;i++){float bw=sw/12,bh=120+((i*67)%150);p.setColor(0xFF111827);c.drawRect(x+i*bw,y+sh-bh,x+(i+1)*bw-6,y+sh,p);
     p.setColor(0xFFFFD54F);for(int j=0;j<8;j++)if((i+j+(int)(t/30))%3!=0)c.drawRect(x+i*bw+10+(j%3)*22,y+sh-bh+16+(j/3)*30,x+i*bw+22+(j%3)*22,y+sh-bh+28+(j/3)*30,p);}
   }else{ // space
    grad(c,x,y,sw,sh,0xFF02010A,0xFF1A237E);p.setColor(Color.WHITE);
    for(int i=0;i<90;i++){float sx=x+((i*137)%(int)sw),sy=y+((i*89+(int)t)%(int)sh);c.drawCircle(sx,sy,i%3+1,p);}
    p.setColor(0xFFFF7043);c.drawCircle(x+sw/2,y+sh/2,74,p);p.setColor(0xFFBF360C);c.drawCircle(x+sw/2-24,y+sh/2-18,16,p);c.drawCircle(x+sw/2+30,y+sh/2+24,12,p);
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(10);p.setColor(0xFF80DEEA);
    c.drawOval(new RectF(x+sw/2-150,y+sh/2-36,x+sw/2+150,y+sh/2+36),p);p.setStyle(Paint.Style.FILL);}
   text(c,new String[]{"NATURE","CITY NIGHT","SPACE"}[clip],x+sw/2,y+sh-24,34,Color.WHITE,true);
   c.restore();
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(0xFF00E5FF);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
   // seats
   p.setColor(0xFF160A0A);for(int i=0;i<9;i++){float sx=W/2-360+i*90;c.drawRoundRect(new RectF(sx,H-190,sx+72,H-110),22,22,p);}
   btn(c,W/2-330,H-104+0,150,0,"noop","");btns.remove(btns.size()-1);
   btn(c,W/2-240,y+sh+52,150,54,"play",playing?"❚❚ PAUSE":"▶ PLAY");
   btn(c,W/2-70,y+sh+52,150,54,"clip","CLIP ▸");
   btn(c,W/2+100,y+sh+52,170,54,"env","HALL ▸");}
  void drawEnv(Canvas c,int W,int H,float ox,float oy){
   if(env==0){grad(c,0,0,W,H,0xFF263238,0xFF101418);p.setColor(0xFF37474F);
    c.drawRect(0,H*0.68f+oy,W,H,p);p.setColor(0xFFFFC400);c.drawCircle(W*0.82f+ox,H*0.24f+oy,42,p);
    p.setColor(0xFF1B5E20);c.drawRect(W*0.08f+ox,H*0.42f+oy,W*0.08f+90+ox,H*0.68f+oy,p);}
   else if(env==1){grad(c,0,0,W,H,0xFFB3E5FC,0xFFFFFFFF);p.setColor(Color.WHITE);
    for(int i=0;i<70;i++)c.drawCircle((i*173+frame*2)%W,(i*97+frame*3)%H,3,p);
    p.setColor(0xFF1B5E20);for(int i=0;i<8;i++){float tx=i*(W/7f)+ox%60;Path tr=new Path();tr.moveTo(tx,H*0.72f);tr.lineTo(tx+55,H*0.34f+oy);tr.lineTo(tx+110,H*0.72f);tr.close();c.drawPath(tr,p);}}
   else if(env==2){grad(c,0,0,W,H,0xFFFF8A65,0xFF311B92);p.setColor(0xFFFFD54F);c.drawCircle(W/2+ox,H*0.58f+oy,86,p);
    p.setColor(0xFF01579B);c.drawRect(0,H*0.66f,W,H,p);p.setColor(0x66FFFFFF);
    for(int i=0;i<20;i++)c.drawRect((i*211+frame*3)%W,H*0.7f+(i%5)*26,(i*211+frame*3)%W+70,H*0.7f+(i%5)*26+4,p);}
   else if(env==3){grad(c,0,0,W,H,0xFF02010A,0xFF12002E);p.setColor(Color.WHITE);
    for(int i=0;i<140;i++)c.drawCircle((i*167+ox)%W,(i*113+oy)%H,i%3+1,p);
    p.setColor(0xFF7E57C2);c.drawCircle(W*0.84f+ox,H*0.26f+oy,58,p);}
   else{ // cinema hall
    grad(c,0,0,W,H,0xFF1A0505,0xFF000000);
    p.setColor(0xFF7F0000);for(int i=0;i<6;i++){c.drawRect(i*26+ox*0.3f,0,i*26+16+ox*0.3f,H,p);c.drawRect(W-i*26-16+ox*0.3f,0,W-i*26+ox*0.3f,H,p);}
    p.setColor(0xFFFFD54F);for(int i=0;i<10;i++)c.drawCircle(W/2-450+i*100,36,5,p);
    text(c,"PIXEL CINEMA",W/2,74,30,0xFFFFD54F,true);}
  }
  void grad(Canvas c,float x,float y,float w,float h,int a,int b){
   p.setShader(new LinearGradient(x,y,x,y+h,a,b,Shader.TileMode.CLAMP));c.drawRect(x,y,x+w,y+h,p);p.setShader(null);}
  void glass(Canvas c,float x,float y,float w,float h){p.setColor(0xB3121A26);c.drawRoundRect(new RectF(x,y,x+w,y+h),28,28,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xFF00E5FF);c.drawRoundRect(new RectF(x,y,x+w,y+h),28,28,p);p.setStyle(Paint.Style.FILL);}
  void text(Canvas c,String s,float x,float y,float sz,int col,boolean center){
   p.setColor(col);p.setTextSize(sz);p.setFakeBoldText(true);p.setTextAlign(center?Paint.Align.CENTER:Paint.Align.LEFT);
   c.drawText(s,x,y,p);p.setTextAlign(Paint.Align.LEFT);p.setFakeBoldText(false);}
  void btn(Canvas c,float x,float y,float w,float h,String id,String label){
   if(h<=0)return;btns.add(new Btn(x,y,w,h,id,label));p.setColor(0xCC1E2A38);
   c.drawRoundRect(new RectF(x,y,x+w,y+h),18,18,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
   p.setColor(0xFF00E5FF);c.drawRoundRect(new RectF(x,y,x+w,y+h),18,18,p);p.setStyle(Paint.Style.FILL);
   text(c,label,x+w/2,y+h/2+10,Math.min(28,w/6+12),Color.WHITE,true);}
  void action(String id){
   if(id.equals("home"))panel=0;else if(id.equals("calc"))panel=1;else if(id.equals("notes"))panel=2;
   else if(id.equals("search"))panel=3;else if(id.equals("game")){panel=4;score=0;lives=3;blocks.clear();}
   else if(id.equals("cinema")){panel=5;env=4;}
   else if(id.equals("env")){env=(env+1)%5;if(env==4)panel=5;}
   else if(id.equals("stereo"))stereo=!stereo;
   else if(id.equals("play"))playing=!playing;
   else if(id.equals("clip"))clip=(clip+1)%3;
   else if(id.equals("bsp")){if(panel==3&&query.length()>0)query=query.substring(0,query.length()-1);
    else if(note.length()>0)note=note.substring(0,note.length()-1);}
   else if(id.equals("space")){if(panel==3)query+=" ";else note+=" ";}
   else if(id.equals("go")){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(query))));}catch(Exception e){}}
   else if(id.startsWith("t")){String ch=id.substring(1);if(panel==3)query+=ch;else note+=ch;}
   else if(id.startsWith("k"))calcKey(id.substring(1));
   invalidate();}
  void calcKey(String k){
   if(k.equals("C")){calc="0";acc=0;op="";}
   else if("+-*/".contains(k)){acc=parse(calc);op=k;calc="0";}
   else if(k.equals("=")){double v=parse(calc),r=v;
    if(op.equals("+"))r=acc+v;else if(op.equals("-"))r=acc-v;else if(op.equals("*"))r=acc*v;else if(op.equals("/"))r=v==0?0:acc/v;
    calc=r==Math.floor(r)?String.valueOf((long)r):String.format(Locale.US,"%.4f",r);op="";}
   else calc=calc.equals("0")?k:calc+k;}
  double parse(String s){try{return Double.parseDouble(s);}catch(Exception e){return 0;}}
  public boolean onTouchEvent(MotionEvent e){float x=e.getX(),y=e.getY();
   if(stereo)x=(x%(getWidth()/2f))*2;
   if(e.getAction()==MotionEvent.ACTION_DOWN){downX=lastTX=x;downY=lastTY=y;
    // two-finger / long area = grab handled on move with pointer count
    for(Btn b:new ArrayList<>(btns))if(b.r.contains(x,y)){action(b.id);return true;}}
   else if(e.getAction()==MotionEvent.ACTION_MOVE){
    if(e.getPointerCount()>=2){wx=clamp(wx+(x-lastTX),-260,260);wy=clamp(wy+(y-lastTY),-160,160);grabbing=true;}
    else if(panel==4)slash(x,y);
    else{lookX=clamp(lookX+(x-lastTX)*0.4f,-90,90);lookY=clamp(lookY+(y-lastTY)*0.3f,-50,50);}
    lastTX=x;lastTY=y;}
   else if(e.getAction()==MotionEvent.ACTION_UP)grabbing=false;
   invalidate();return true;}
 }
}
