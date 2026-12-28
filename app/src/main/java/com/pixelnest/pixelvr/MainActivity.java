package com.pixelnest.pixelvr;
import android.Manifest;import android.app.Activity;import android.content.*;import android.content.pm.PackageManager;
import android.graphics.*;import android.hardware.Sensor;import android.hardware.SensorEvent;import android.hardware.SensorEventListener;import android.hardware.SensorManager;import android.widget.FrameLayout;import android.net.Uri;import android.os.Bundle;
import android.view.*;import android.webkit.*;import java.text.SimpleDateFormat;import java.util.*;
@SuppressWarnings("deprecation")
public class MainActivity extends Activity implements SensorEventListener{
 VrView vr;android.hardware.Camera cam;SurfaceView preview;SensorManager sm;Sensor gyro;boolean surfaceReady=false,useFront=false;int camOrient=90;
 protected void onCreate(Bundle b){super.onCreate(b);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  FrameLayout root=new FrameLayout(this);
  preview=new SurfaceView(this);preview.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));root.addView(preview);
  preview.getHolder().addCallback(new SurfaceHolder.Callback(){
   public void surfaceCreated(SurfaceHolder h){surfaceReady=true;if(vr!=null&&vr.camGranted)startCamera();}
   public void surfaceChanged(SurfaceHolder h,int f,int w,int hh){surfaceReady=true;if(vr!=null&&vr.camGranted&&cam==null)startCamera();}
   public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;releaseCamera();}});
  vr=new VrView(this);vr.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));root.addView(vr);
  setContentView(root);
  sm=(SensorManager)getSystemService(SENSOR_SERVICE);if(sm!=null)gyro=sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
  vr.postDelayed(()->askCamera(),500);
 }
 void askCamera(){if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){vr.camMsg="Camera permission: ALLOW chap din";requestPermissions(new String[]{Manifest.permission.CAMERA},7);}else{vr.camGranted=true;startCamera();}}
 public void onRequestPermissionsResult(int r,String[]p,int[]g){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){vr.camGranted=true;vr.camMsg="Camera ON - haat dekhan";startCamera();}else vr.camMsg="Permission na dile haat tracking hobe na - ALLOW button chap din";}
 void releaseCamera(){try{if(cam!=null){cam.setPreviewCallback(null);try{cam.stopPreview();}catch(Exception ignored){}cam.release();}}catch(Exception ignored){}cam=null;}
 synchronized void startCamera(){if(cam!=null||!surfaceReady)return;
  try{int id=-1,fallback=0;
   for(int i=0;i<android.hardware.Camera.getNumberOfCameras();i++){android.hardware.Camera.CameraInfo ci=new android.hardware.Camera.CameraInfo();android.hardware.Camera.getCameraInfo(i,ci);
    int want=useFront?android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT:android.hardware.Camera.CameraInfo.CAMERA_FACING_BACK;
    if(ci.facing==want)id=i;}
   if(id<0)id=fallback;
   cam=android.hardware.Camera.open(id);
   android.hardware.Camera.Parameters pr=cam.getParameters();android.hardware.Camera.Size best=null;
   for(android.hardware.Camera.Size sz:pr.getSupportedPreviewSizes())if(sz.width<=640&&sz.width>=320&&(best==null||sz.width>best.width))best=sz;
   if(best==null)for(android.hardware.Camera.Size sz:pr.getSupportedPreviewSizes())if(best==null||sz.width<best.width)best=sz;
   if(best!=null)pr.setPreviewSize(best.width,best.height);
   try{java.util.List<String>fm=pr.getSupportedFocusModes();if(fm!=null&&fm.contains(android.hardware.Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO))pr.setFocusMode(android.hardware.Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO);}catch(Exception ignored){}
   try{int maxEc=pr.getMaxExposureCompensation();if(maxEc>0)pr.setExposureCompensation(Math.min(maxEc,2));}catch(Exception ignored){}
   cam.setParameters(pr);
   android.hardware.Camera.CameraInfo info=new android.hardware.Camera.CameraInfo();android.hardware.Camera.getCameraInfo(id,info);
   int rot=getWindowManager().getDefaultDisplay().getRotation();int deg=rot==Surface.ROTATION_90?90:rot==Surface.ROTATION_180?180:rot==Surface.ROTATION_270?270:0;
   int orient=useFront?(info.orientation+deg)%360:(info.orientation-deg+360)%360;
   camOrient=orient;cam.setDisplayOrientation(orient);
   cam.setPreviewDisplay(preview.getHolder());
   cam.setPreviewCallback((data,c)->{try{vr.analyze(data,c.getParameters().getPreviewSize());}catch(Exception ignored){}});
   cam.startPreview();vr.camMsg=(useFront?"Front":"Back")+" camera ON - baire haat dekhan, button-e dhore rakhun = tap";
  }catch(Exception e){releaseCamera();vr.camMsg="Camera start holo na - CAM button chap din / touch mode";}}
 // browser tabs (real WebView, drawn into floating window)
 java.util.ArrayList<WebView>tabs=new java.util.ArrayList<>();java.util.ArrayList<String>tabTitles=new java.util.ArrayList<>();int activeTab=0;Bitmap webBmp=null;long webBmpAt=0;
 WebView makeTab(String url,String title){WebView w=new WebView(this);w.setLayerType(View.LAYER_TYPE_SOFTWARE,null);WebSettings ws=w.getSettings();ws.setJavaScriptEnabled(true);ws.setDomStorageEnabled(true);ws.setLoadWithOverviewMode(true);ws.setUseWideViewPort(true);ws.setBuiltInZoomControls(true);ws.setDisplayZoomControls(false);w.setWebViewClient(new WebViewClient());w.measure(View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY));w.layout(0,0,1000,560);w.loadUrl(url);tabs.add(w);tabTitles.add(title);activeTab=tabs.size()-1;webBmp=null;return w;}
 void ensureTabs(){if(tabs.isEmpty()){makeTab("https://www.google.com","Google");activeTab=0;}}
 Bitmap webBitmap(){try{long now=System.currentTimeMillis();if(webBmp==null||now-webBmpAt>600){if(webBmp==null)webBmp=Bitmap.createBitmap(1000,560,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(webBmp);cv.drawColor(Color.WHITE);if(activeTab<tabs.size())tabs.get(activeTab).draw(cv);webBmpAt=now;}}catch(Exception ignored){}return webBmp;}
 void webTap(float fx,float fy){if(activeTab>=tabs.size())return;WebView w=tabs.get(activeTab);long t=android.os.SystemClock.uptimeMillis();float x=fx*1000,y=fy*560;w.dispatchTouchEvent(MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0));w.dispatchTouchEvent(MotionEvent.obtain(t,t+60,MotionEvent.ACTION_UP,x,y,0));webBmpAt=0;}
 protected void onResume(){super.onResume();if(sm!=null&&gyro!=null)sm.registerListener(this,gyro,SensorManager.SENSOR_DELAY_GAME);vr.running=true;vr.post(()->vr.loop());if(vr.camGranted)startCamera();}
 protected void onPause(){super.onPause();releaseCamera();if(sm!=null)sm.unregisterListener(this);vr.running=false;
  getSharedPreferences("vr",0).edit().putString("note",vr.note).putInt("env",vr.env).apply();}
 protected void onDestroy(){releaseCamera();try{for(WebView w:tabs)w.destroy();}catch(Exception ignored){}super.onDestroy();}
 public void onSensorChanged(SensorEvent e){float[]m=new float[9],o=new float[3];SensorManager.getRotationMatrixFromVector(m,e.values);SensorManager.getOrientation(m,o);
  vr.gyroX=o[0]*60f;vr.gyroY=o[1]*40f;}
 public void onAccuracyChanged(Sensor s,int a){}

 class Btn{RectF r;String id,label;Btn(float x,float y,float w,float h,String i,String l){r=new RectF(x,y,x+w,y+h);id=i;label=l;}}
 class Block{float x,y,v;int c;String ch;Block(float x,int c,String ch){this.x=x;y=-60;v=3+new Random().nextFloat()*3;this.c=c;this.ch=ch;}}

 class VrView extends View{
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);ArrayList<Btn>btns=new ArrayList<>();ArrayList<Block>blocks=new ArrayList<>();
  int env=4,panel=0; //0 home 1 calc 2 notes 3 search 4 game 5 cinema
  boolean stereo=false,running=true,playing=true,camGranted=false,passthrough=true,full=false;float winScale=1f,pinchDist=0;int clip=0;float lookX,lookY,gyroX,gyroY,wx,wy;
  float headX=0.5f,headY=0.45f,headCX=0.5f,headCY=0.45f,headSens=1.2f,eyeShift=0;byte[]prevFrame=null;Bitmap[]envImgs=new Bitmap[5];RectF webRect=null;float dwellHX,dwellHY;
  float handX=-1,handY=-1,handArea=0,baseArea=0,depth=0.72f,dotGap=90,pinchAmt=0;long dwellStart=0,lastHandAt=0,pinchAt=0;boolean pinched=false,pinchFired=false;float pinchStartWX,pinchStartWY,pinchStartHX,pinchStartHY;String dwellId="",camMsg="Hand: show hand to camera";
  String calc="0",note="",query="";double acc=0;String op="";
  int score=0,lives=3;long lastSpawn=0,frame=0;float downX,downY,lastTX,lastTY;boolean grabbing=false;float grabDX,grabDY;
  Random rnd=new Random();
  void loop(){if(running){try{frame++;update();invalidate();}catch(Exception ignored){}postDelayed(()->loop(),50);}} // 20fps battery save
  VrView(Context c){super(c);setBackgroundColor(Color.TRANSPARENT);env=getSharedPreferences("vr",0).getInt("env",4);note=getSharedPreferences("vr",0).getString("note","");headSens=getSharedPreferences("vr",0).getFloat("headSens",1.2f);
   String[]names={"env_room.jpg","env_snow.jpg","env_sunset.jpg","env_space.jpg","env_cinema.jpg"};
   for(int i=0;i<5;i++)try{envImgs[i]=BitmapFactory.decodeStream(c.getAssets().open(names[i]));}catch(Exception ignored){}}
  float[] toScreen(float fx,float fy){ // camera frame (landscape) -> screen (portrait)
   float dx,dy;
   if(camOrient==90){dx=1f-fy;dy=fx;}
   else if(camOrient==270){dx=fy;dy=1f-fx;}
   else if(camOrient==180){dx=1f-fx;dy=1f-fy;}
   else{dx=fx;dy=fy;}
   if(useFront)dx=1f-dx;
   return new float[]{dx,dy};}
 void analyze(byte[]d,android.hardware.Camera.Size s){if(d==null||s==null)return;try{int W=s.width,H=s.height;
   int GW=40,GH=30;int[]grid=new int[GW*GH];int step=6;
   for(int y=0;y<H;y+=step)for(int x=0;x<W;x+=step){int yi=y*W+x;int Y=d[yi]&255;
    int uv=W*H+(y/2)*W+(x&~1);if(uv+1>=d.length)continue;int V=(d[uv]&255)-128,U=(d[uv+1]&255)-128;
    int Cb=U+128,Cr=V+128;
    int R=(int)(Y+1.402*V),G=(int)(Y-0.344*U-0.714*V),B=(int)(Y+1.772*U);
    boolean skin=Y>35&&Cb>70&&Cb<135&&Cr>125&&Cr<180&&R>G&&R>B&&(R-Math.min(G,B))>12;
    if(!skin)continue;
    int diff=prevFrame!=null&&yi<prevFrame.length?Math.abs(Y-(prevFrame[yi]&255)):0;
    int wgt=diff>18?3:1; // moving skin weighted, static hand still counts
    int gx=Math.min(GW-1,x*GW/W),gy=Math.min(GH-1,y*GH/H);
    grid[gy*GW+gx]+=wgt;}
   if(prevFrame==null||prevFrame.length<d.length)prevFrame=new byte[d.length];
   System.arraycopy(d,0,prevFrame,0,d.length);
   // densest 5x5 neighbourhood = hand blob (rejects scattered skin-colour background)
   int best=0,bx=0,by=0;
   for(int gy=2;gy<GH-2;gy++)for(int gx=2;gx<GW-2;gx++){int sum=0;
    for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++)sum+=grid[(gy+j)*GW+gx+i];
    if(sum>best){best=sum;bx=gx;by=gy;}}
   if(best>90){float fx=(bx+0.5f)/GW,fy=(by+0.5f)/GH;
    float[]sc=toScreen(fx,fy);float cx=clamp(sc[0],0.02f,0.98f),cy=clamp(sc[1],0.02f,0.98f);
    if(handX<0||System.currentTimeMillis()-lastHandAt>2000){handX=cx;handY=cy;}
    float dist=(float)Math.hypot(cx-handX,cy-handY);
    float a=dist>0.25f?0.85f:0.45f; // fast catch-up, smooth when close
    handX=handX*(1-a)+cx*a;handY=handY*(1-a)+cy*a;
    handArea=best;if(baseArea==0)baseArea=best;
    if(!pinched)baseArea=baseArea*0.998f+best*0.002f;
    lastHandAt=System.currentTimeMillis();
    camMsg=pinched?"PINCH CONNECTED - haat narale window sorbe":"Hand tracked - dui bindu ek korte haat camera-r kache anun = pinch";
   }else if(camGranted&&System.currentTimeMillis()-lastHandAt>1500){handX=-1;camMsg="Haat camera-r baire dekhan (alo-te, pichone faka jayga)";}
  }catch(Exception ignored){}}
 void update(){
   boolean handLive=handX>=0&&System.currentTimeMillis()-lastHandAt<1500;
   // two dots: gap shrinks as hand comes closer (blob grows). Merge = pinch connect.
   float ratio=(handLive&&baseArea>0)?handArea/baseArea:1f;
   pinchAmt=clamp((ratio-1.15f)/0.55f,0f,1f);
   dotGap=96f-(96f-14f)*pinchAmt;
   boolean nowPinch=handLive&&pinchAmt>0.75f;
   if(nowPinch&&!pinched){pinched=true;pinchAt=System.currentTimeMillis();
    pinchStartWX=wx;pinchStartWY=wy;pinchStartHX=handX*getWidth();pinchStartHY=handY*getHeight();
    // point-and-pinch: if dots are over a button, click it (Quest style)
    Btn hov=null;for(Btn b:btns)if(b.r.contains(handX*getWidth(),handY*getHeight()))hov=b;
    if(hov!=null&&!hov.id.equals("webtap")){action(hov.id);pinchFired=true;}
    else if(hov!=null){dwellHX=handX*getWidth();dwellHY=handY*getHeight();action("webtap");pinchFired=true;}
    else pinchFired=false;}
   if(pinched&&handLive&&!pinchFired){grabbing=true;
    wx=clamp(pinchStartWX+(handX*getWidth()-pinchStartHX),-420,420);
    wy=clamp(pinchStartWY+(handY*getHeight()-pinchStartHY),-220,220);}
   if(!nowPinch&&pinched){pinched=false;grabbing=false;}
   if(panel==4){long now=System.currentTimeMillis();
    if(now-lastSpawn>900){lastSpawn=now;blocks.add(new Block(80+rnd.nextFloat()*Math.max(200,getWidth()-160),new int[]{0xFF00E5FF,0xFFFF2D78,0xFFFFC400,0xFF69F0AE}[rnd.nextInt(4)],""+"ABCDXYZ".charAt(rnd.nextInt(7))));}
    Iterator<Block>it=blocks.iterator();while(it.hasNext()){Block bl=it.next();bl.y+=bl.v;
     if(bl.y>getHeight()-40){it.remove();lives--;if(lives<=0){lives=3;score=0;blocks.clear();}}}
    if(handLive)slash(handX*getWidth(),handY*getHeight());
   }
  }
 float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}
  float worldX(){return -(headX-headCX)*420f*headSens+eyeShift;} // tabs world-locked: head right -> window left
  float worldY(){return -(headY-headCY)*260f*headSens;}
  void slash(float x,float y){Iterator<Block>it=blocks.iterator();while(it.hasNext()){Block bl=it.next();
   if(Math.hypot(bl.x-x,bl.y-y)<70){it.remove();score+=10;}}}
  protected void onDraw(Canvas c){super.onDraw(c);btns.clear();try{drawAll(c);}catch(Exception ignored){}}
  void drawAll(Canvas c){
   if(stereo){int w=getWidth()/2;eyeShift=-14;c.save();c.clipRect(0,0,w,getHeight());c.translate(0,0);c.scale(0.5f,1f);scene(c,getWidth(),getHeight());c.restore();
    eyeShift=14;c.save();c.clipRect(w,0,getWidth(),getHeight());c.translate(w,0);c.scale(0.5f,1f);scene(c,getWidth(),getHeight());c.restore();
    p.setColor(0xFF222222);c.drawRect(w-2,0,w+2,getHeight(),p);
   eyeShift=0;}else scene(c,getWidth(),getHeight());
   // hand cursor FRONT layer: two dots (thumb+index), merge = pinch connect
   if(handX>=0){float hx=handX*getWidth(),hy=handY*getHeight();
    Btn hov=null;for(Btn b:btns)if(b.r.contains(hx,hy))hov=b;
    if(hov!=null&&!pinched){if(!hov.id.equals(dwellId)){dwellId=hov.id;dwellStart=System.currentTimeMillis();}
     float pr=Math.min(1,(System.currentTimeMillis()-dwellStart)/1100f);
     p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(6);p.setColor(0xFFFF2D20);
     c.drawArc(new RectF(hx-44,hy-44,hx+44,hy+44),-90,360*pr,false,p);p.setStyle(Paint.Style.FILL);
     if(pr>=1){dwellId="";dwellStart=System.currentTimeMillis()+700;dwellHX=hx;dwellHY=hy;action(hov.id);}}
    else dwellId="";
    float d1x=hx-dotGap/2,d2x=hx+dotGap/2;
    // connect line between dots, turns red+thick when merged
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(pinched?8:3);
    p.setColor(pinched?0xFFFF2D20:0xAA00E5FF);c.drawLine(d1x,hy,d2x,hy,p);p.setStyle(Paint.Style.FILL);
    // glow + dots
    p.setColor(pinched?0x55FF2D20:0x3300E5FF);c.drawCircle(d1x,hy,34,p);c.drawCircle(d2x,hy,34,p);
    p.setColor(pinched?0xFFFF2D20:0xFF00E5FF);c.drawCircle(d1x,hy,17,p);c.drawCircle(d2x,hy,17,p);
    p.setColor(Color.WHITE);c.drawCircle(d1x,hy,6,p);c.drawCircle(d2x,hy,6,p);
    text(c,pinched?"● PINCH CONNECTED":"○ ○ dui bindu ek korun",hx,hy-58,27,pinched?0xFFFF2D20:0xFF00E5FF,true);}
  }
  void scene(Canvas c,int W,int H){float ox=lookX+gyroX,oy=lookY+gyroY;if(passthrough&&camGranted){p.setColor(0x22000000);c.drawRect(0,0,W,H,p);}else drawEnv(c,W,H,ox,oy);
   // top bar
   glass(c,24,20,W-300,64);text(c,"PIXEL VR",44,62,34,Color.WHITE,false);
   text(c,new SimpleDateFormat("hh:mm a",Locale.ENGLISH).format(new Date()),250,62,28,0xFFB0BEC5,false);
   btn(c,W-560,28,120,48,"stereo",stereo?"2D":"STEREO");btn(c,W-420,28,120,48,"env","ENV ▸");
   text(c,camMsg,44,112,24,0xCCFFFFFF,false);
   if(!camGranted)btn(c,44,128,430,64,"camperm","📷 CAMERA ALLOW KORUN");
   btn(c,W-560,92,104,44,"headminus","HEAD −");btn(c,W-446,92,104,44,"headplus","HEAD +");btn(c,W-332,92,104,44,"headcal","CENTER");
   btn(c,44,H-168,120,52,"sizeminus","− SIZE");btn(c,176,H-168,120,52,"sizeplus","+ SIZE");btn(c,308,H-168,130,52,"fullbtn",full?"SMALL":"FULL ⛶");btn(c,452,H-168,110,52,"moveleft","◀ LEFT");btn(c,574,H-168,110,52,"moveright","RIGHT ▶");btn(c,698,H-168,120,52,"depthminus","DEPTH −");btn(c,830,H-168,120,52,"depthplus","DEPTH +");
   btn(c,W-452,H-168,150,52,"realbtn",passthrough?"ENV ▸":"REAL CAM");btn(c,W-290,H-168,150,52,"camside",useFront?"CAM: FRONT":"CAM: BACK");
   if(panel==0)home(c,W,H);else if(panel==1)calcPanel(c,W,H);else if(panel==2)keyboard(c,W,H,false);
   else if(panel==3)keyboard(c,W,H,true);else if(panel==4)game(c,W,H);else if(panel==6)browser(c,W,H);else cinema(c,W,H);
   // dock
   String[][]dock={{"home","HOME"},{"browser","BROWSER"},{"calc","CALC"},{"notes","NOTES"},{"search","SEARCH"},{"cinema","CINEMA"},{"game","GAME"}};
   float dw=Math.min(150,(W-80)/7f),x0=(W-dw*7-60)/2;
   for(int i=0;i<7;i++)btn(c,x0+i*(dw+10),H-92,dw,64,dock[i][0],dock[i][1]);
  }
  void home(Canvas c,int W,int H){
   float pw=(full?W-60:Math.min(620,W-160)*winScale*depth/0.72f),x=(W-pw)/2+wx+worldX(),y=150+wy+worldY();
   // depth shadow: window far behind hand
   p.setColor(0x55000000);c.drawRoundRect(new RectF(x+18,y+24,x+pw+18,y+560),30,30,p);
   glass(c,x,y,pw,560);
   text(c,"Floating Apps  ·  dure",x+36,y+58,36,Color.WHITE,false);
   text(c,"Haat samne, tab pichone · pinch = click/drag",x+36,y+96,24,0xFFB0BEC5,false);
   String[][]apps={{"browser","🌐  Browser Tabs"},{"cinema","🎬  Cinema Hall"},{"calc","🧮  Calculator"},{"notes","📝  Notes"},{"search","🔎  Search"},{"game","⚔  Beat Slice"}};
   for(int i=0;i<6;i++)btn(c,x+36,y+122+i*72,pw-72,58,apps[i][0],apps[i][1]);}
 void calcPanel(Canvas c,int W,int H){float pw=520,ph=430,x=(W-pw)/2+wx+worldX(),y=130+wy+worldY();glass(c,x,y,pw,ph);
   text(c,calc,x+pw-36,y+70,52,Color.WHITE,true);
   String[]ks={"7","8","9","/","4","5","6","*","1","2","3","-","0","C","=","+"};
   for(int i=0;i<16;i++)btn(c,x+28+(i%4)*118,y+100+(i/4)*76,104,62,"k"+ks[i],ks[i]);}
  void keyboard(Canvas c,int W,int H,boolean search){float pw=Math.min(980,W-100),x=(W-pw)/2+wx+worldX(),y=140+wy+worldY();glass(c,x,y,pw,360);
   text(c,search?"Search":"Notes",(float)x+34,y+56,36,Color.WHITE,false);
   text(c,search?query+"|":note+"|",x+34,y+112,32,0xFF00E5FF,false);
   String[]rows={"QWERTYUIOP","ASDFGHJKL","ZXCVBNM"};
   for(int r=0;r<3;r++)for(int i=0;i<rows[r].length();i++)
    btn(c,x+34+i*((pw-68)/10),y+140+r*62,(pw-68)/10-8,50,"t"+rows[r].charAt(i),""+rows[r].charAt(i));
   btn(c,x+34,y+326,180,44,"bsp","⌫");btn(c,x+230,y+326,260,44,"space","SPACE");
   if(search)btn(c,x+pw-220,y+326,186,44,"go","GO →");}
  void browser(Canvas c,int W,int H){ensureTabs();
   float pw=full?W-40:Math.min(1080,W-90)*winScale*depth/0.72f,ph=full?H-190:Math.min(560,H-230)*winScale*depth/0.72f,x=(W-pw)/2+(full?0:wx+worldX()),y=full?120:140+wy+worldY();
   glass(c,x-14,y-64,pw+28,ph+86);
   for(int i=0;i<tabs.size()&&i<4;i++)btn(c,x+i*196,y-56,186,48,"tab"+i,(i==activeTab?"● ":"")+tabTitles.get(i));
   btn(c,x+Math.min(tabs.size(),4)*196,y-56,90,48,"newtab","+ TAB");
   btn(c,x+pw-286,y-56,86,48,"webback","←");btn(c,x+pw-192,y-56,86,48,"webreload","↻");btn(c,x+pw-98,y-56,86,48,"closetab","✕");
   webRect=new RectF(x,y,x+pw,y+ph);
   c.save();c.clipRect(webRect);c.drawBitmap(webBitmap(),null,webRect,p);c.restore();
   btns.add(new Btn(x,y,pw,ph,"webtap","")); // hand dwell tap inside page (invisible)
   btn(c,x+pw+22,y+80,64,90,"scrollup","▲");btn(c,x+pw+22,y+190,64,90,"scrolldown","▼");}
  void game(Canvas c,int W,int H){text(c,"BEAT SLICE  Score "+score+"   Lives "+lives,44,160,38,Color.WHITE,false);
   text(c,"Slash blocks with hand / finger swipe",44,200,26,0xFFB0BEC5,false);
   for(Block bl:blocks){p.setColor(bl.c);c.drawRoundRect(new RectF(bl.x-42,bl.y-42,bl.x+42,bl.y+42),18,18,p);
    text(c,bl.ch,bl.x,bl.y+16,42,Color.BLACK,true);}}
  void cinema(Canvas c,int W,int H){
   // curved screen: arc-ish trapezoid with animated clip inside
   float sw=(full?W-40:Math.min(980,W-160)*winScale),sh=sw*0.52f,x=(W-sw)/2+wx+worldX(),y=130+wy+worldY();
   Path path=new Path();path.moveTo(x,y+26);path.quadTo(x+sw/2,y-34,x+sw,y+26);
   path.lineTo(x+sw-26,y+sh);path.quadTo(x+sw/2,y+sh+34,x+26,y+sh);path.close();
   c.save();c.clipPath(path);
   long t=playing?frame:0;
   Bitmap clipImg=envImgs[new int[]{0,1,2}[clip]];
   if(clipImg!=null){float zoom=playing?1.08f+0.04f*(float)Math.sin(t/90.0):1.08f;
    float iw=sw*zoom,ih=sh*zoom;c.drawBitmap(clipImg,null,new RectF(x-(iw-sw)/2,y-(ih-sh)/2,x+(iw+sw)/2,y+(ih+sh)/2),p);}
   text(c,new String[]{"COZY ROOM","SNOW FOREST","SUNSET SEA"}[clip],x+sw/2,y+sh-24,34,Color.WHITE,true);
   c.restore();
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(0xFF00E5FF);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
   // seats
   p.setColor(0xFF160A0A);for(int i=0;i<9;i++){float sx=W/2-360+i*90;c.drawRoundRect(new RectF(sx,H-190,sx+72,H-110),22,22,p);}
   btn(c,W/2-330,H-104+0,150,0,"noop","");btns.remove(btns.size()-1);
   btn(c,W/2-240,y+sh+52,150,54,"play",playing?"❚❚ PAUSE":"▶ PLAY");
   btn(c,W/2-70,y+sh+52,150,54,"clip","CLIP ▸");
   btn(c,W/2+100,y+sh+52,170,54,"env","HALL ▸");}
  void drawEnv(Canvas c,int W,int H,float ox,float oy){
   Bitmap img=envImgs[env];
   if(img!=null){float scale=Math.max((float)W/img.getWidth(),(float)H/img.getHeight())*1.22f;
    float iw=img.getWidth()*scale,ih=img.getHeight()*scale;
    float px=(W-iw)/2+ox*1.6f-(headX-headCX)*520f*headSens+eyeShift*0.5f;
    float py=(H-ih)/2+oy*1.2f-(headY-headCY)*320f*headSens;
    c.drawBitmap(img,null,new RectF(px,py,px+iw,py+ih),p);
    p.setColor(0x33000000);c.drawRect(0,0,W,H,p);
    if(env==4)text(c,"PIXEL CINEMA",W/2,74,30,0xFFFFD54F,true);
   }else grad(c,0,0,W,H,0xFF101418,0xFF000000);}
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
  void action(String id){try{
   if(id.equals("moveleft")){wx=clamp(wx-90,-420,420);camMsg="Window left";}else if(id.equals("moveright")){wx=clamp(wx+90,-420,420);camMsg="Window right";}else if(id.equals("depthminus")){depth=clamp(depth-0.12f,0.45f,1.15f);camMsg="Depth "+Math.round(depth*100)+"% (kom = aro dure)";}else if(id.equals("depthplus")){depth=clamp(depth+0.12f,0.45f,1.15f);camMsg="Depth "+Math.round(depth*100)+"% (beshi = kache)";}else if(id.equals("sizeminus")){winScale=clamp(winScale-0.15f,0.45f,1.6f);full=false;camMsg="Window size "+Math.round(winScale*100)+"%";}
   else if(id.equals("sizeplus")){winScale=clamp(winScale+0.15f,0.45f,1.6f);camMsg="Window size "+Math.round(winScale*100)+"%";}
   else if(id.equals("fullbtn"))full=!full;
   else if(id.equals("realbtn"))passthrough=!passthrough;
   else if(id.equals("camside")){useFront=!useFront;handX=-1;baseArea=0;releaseCamera();startCamera();}
   else if(id.equals("camperm"))askCamera();
   else if(id.equals("headminus")){headSens=clamp(headSens-0.2f,0.4f,2.6f);getSharedPreferences("vr",0).edit().putFloat("headSens",headSens).apply();camMsg="Head sensitivity "+String.format(Locale.US,"%.1f",headSens);}
   else if(id.equals("headplus")){headSens=clamp(headSens+0.2f,0.4f,2.6f);getSharedPreferences("vr",0).edit().putFloat("headSens",headSens).apply();camMsg="Head sensitivity "+String.format(Locale.US,"%.1f",headSens);}
   else if(id.equals("headcal")){headCX=headX;headCY=headY;camMsg="Head center set";}
   else if(id.equals("browser")){panel=6;ensureTabs();}
   else if(id.startsWith("tab")&&id.length()==4){activeTab=Integer.parseInt(id.substring(3));webBmpAt=0;}
   else if(id.equals("newtab")){String[][]presets={{"https://www.google.com","Google"},{"https://m.youtube.com","YouTube"},{"https://en.wikipedia.org","Wikipedia"},{"https://www.bing.com","Bing"}};String[]pr=presets[tabs.size()%4];if(tabs.size()<4)makeTab(pr[0],pr[1]);}
   else if(id.equals("closetab")){if(tabs.size()>1){tabs.remove(activeTab);tabTitles.remove(activeTab);activeTab=Math.max(0,activeTab-1);webBmpAt=0;}}
   else if(id.equals("webback")){if(activeTab<tabs.size()&&tabs.get(activeTab).canGoBack())tabs.get(activeTab).goBack();webBmpAt=0;}
   else if(id.equals("webreload")){if(activeTab<tabs.size())tabs.get(activeTab).reload();webBmpAt=0;}
   else if(id.equals("scrollup")){if(activeTab<tabs.size())tabs.get(activeTab).scrollBy(0,-420);webBmpAt=0;}
   else if(id.equals("scrolldown")){if(activeTab<tabs.size())tabs.get(activeTab).scrollBy(0,420);webBmpAt=0;}
   else if(id.equals("webtap")){if(webRect!=null)webTap(clamp((dwellHX-webRect.left)/webRect.width(),0,1),clamp((dwellHY-webRect.top)/webRect.height(),0,1));}
   else if(id.equals("home"))panel=0;else if(id.equals("calc"))panel=1;else if(id.equals("notes"))panel=2;
   else if(id.equals("search"))panel=3;else if(id.equals("game")){panel=4;score=0;lives=3;blocks.clear();}
   else if(id.equals("cinema")){panel=5;env=4;}
   else if(id.equals("env")){env=(env+1)%5;if(env==4)panel=5;}
   else if(id.equals("stereo"))stereo=!stereo;
   else if(id.equals("play"))playing=!playing;
   else if(id.equals("clip"))clip=(clip+1)%3;
   else if(id.equals("bsp")){if(panel==3&&query.length()>0)query=query.substring(0,query.length()-1);
    else if(note.length()>0)note=note.substring(0,note.length()-1);}
   else if(id.equals("space")){if(panel==3)query+=" ";else note+=" ";}
   else if(id.equals("go")){ensureTabs();if(tabs.size()<4)makeTab("https://www.google.com/search?q="+Uri.encode(query),"Search");else tabs.get(activeTab).loadUrl("https://www.google.com/search?q="+Uri.encode(query));panel=6;webBmpAt=0;}
   else if(id.startsWith("t")){String ch=id.substring(1);if(panel==3)query+=ch;else note+=ch;}
   else if(id.startsWith("k"))calcKey(id.substring(1));
   }catch(Exception ignored){}invalidate();}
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
    for(Btn b:new ArrayList<>(btns))if(b.r.contains(x,y)&&!b.id.equals("webtap")){action(b.id);return true;}
    if(panel==6&&webRect!=null&&webRect.contains(x,y)){webTap((x-webRect.left)/webRect.width(),(y-webRect.top)/webRect.height());return true;}}
   else if(e.getAction()==MotionEvent.ACTION_MOVE){
    if(e.getPointerCount()>=2){float d=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
     if(pinchDist>0&&d>0){winScale=clamp(winScale*d/pinchDist,0.45f,1.6f);full=false;}
     pinchDist=d;grabbing=true;}
    else if(panel==4)slash(x,y);
    else{lookX=clamp(lookX+(x-lastTX)*0.4f,-90,90);lookY=clamp(lookY+(y-lastTY)*0.3f,-50,50);}
    lastTX=x;lastTY=y;}
   else if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_POINTER_UP){grabbing=false;pinchDist=0;}
   invalidate();return true;}
 }
}
