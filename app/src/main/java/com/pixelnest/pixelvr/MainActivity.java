package com.pixelnest.pixelvr;
import android.Manifest;import android.app.Activity;import android.content.*;import android.content.pm.PackageManager;
import android.graphics.*;import android.hardware.Sensor;import android.hardware.SensorEvent;import android.hardware.SensorEventListener;import android.hardware.SensorManager;import android.widget.FrameLayout;import android.net.Uri;import android.os.Bundle;
import android.view.*;import android.webkit.*;import com.google.mediapipe.framework.image.*;import com.google.mediapipe.tasks.core.*;import com.google.mediapipe.tasks.vision.core.RunningMode;import com.google.mediapipe.tasks.vision.handlandmarker.*;import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;import java.text.SimpleDateFormat;import java.util.*;
@SuppressWarnings("deprecation")
public class MainActivity extends Activity implements SensorEventListener{
 VrView vr;SurfaceView camSurface;volatile boolean surfaceReady=false;volatile long frameCount=0,lastFrameAt=0;int fpsShown=0;long fpsWindowAt=0;int fpsCount=0;android.os.PowerManager.WakeLock wake;android.hardware.Camera cam;android.graphics.SurfaceTexture camTex;SensorManager sm;Sensor gyro;boolean useFront=false;int camOrient=90;volatile Bitmap camBmp=null,handBmp=null;HandLandmarker mp=null;volatile boolean mpReady=false;long lastMpFeed=0,lastMpTs=0;long camBmpAt=0,lastAnalyzeAt=0;int camRetry=0;volatile byte[] pendFrame=null;volatile android.hardware.Camera.Size pendSize=null;volatile boolean frameWorker=false;
 protected void onCreate(Bundle b){super.onCreate(b);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON|WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
  try{android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);wake=pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK|android.os.PowerManager.ON_AFTER_RELEASE,"PixelVR:vr");wake.setReferenceCounted(false);}catch(Exception ignored){}
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
  FrameLayout root=new FrameLayout(this);
  camSurface=new SurfaceView(this);camSurface.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));root.addView(camSurface);
  camSurface.getHolder().addCallback(new SurfaceHolder.Callback(){
   public void surfaceCreated(SurfaceHolder h){surfaceReady=true;if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();}
   public void surfaceChanged(SurfaceHolder h,int f,int w,int hh){surfaceReady=true;if(cam==null&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();}
   public void surfaceDestroyed(SurfaceHolder h){surfaceReady=false;releaseCamera();}});
  vr=new VrView(this);vr.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));root.addView(vr);
  setContentView(root);
  sm=(SensorManager)getSystemService(SENSOR_SERVICE);if(sm!=null)gyro=sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
  vr.postDelayed(()->askCamera(),300);initMediaPipe();
 }
 void initMediaPipe(){new Thread(()->{try{
   BaseOptions bo=BaseOptions.builder().setModelAssetPath("hand_landmarker.task").setDelegate(Delegate.CPU).build();
   HandLandmarker.HandLandmarkerOptions o=HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(bo)
    .setRunningMode(RunningMode.LIVE_STREAM).setNumHands(2)
    .setMinHandDetectionConfidence(0.45f).setMinHandPresenceConfidence(0.45f).setMinTrackingConfidence(0.45f)
    .setResultListener((res,img)->{try{vr.onMpResult(res);}catch(Exception ignored){}})
    .setErrorListener(e->{}).build(); // one bad frame must not kill hand tracking forever
   mp=HandLandmarker.createFromOptions(this,o);mpReady=true;vr.camMsg="MediaPipe hand tracking ON - back camera-te haat dekhan";
  }catch(Exception e){mpReady=false;}}).start();}
 void feedMediaPipe(Bitmap b){if(!mpReady||mp==null||b==null)return;long now=System.currentTimeMillis();
  if(now-lastMpFeed<90)return;lastMpFeed=now;
  try{long ts=android.os.SystemClock.uptimeMillis();if(ts<=lastMpTs)ts=lastMpTs+1;lastMpTs=ts;
   mp.detectAsync(new BitmapImageBuilder(b).build(),ts);}catch(Exception ignored){}}
 void askCamera(){if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){vr.camGranted=false;vr.camMsg="Camera permission: ALLOW chap din";requestPermissions(new String[]{Manifest.permission.CAMERA},7);}else{vr.camGranted=true;camRetry=0;startCamera();}}
 public void onRequestPermissionsResult(int r,String[]p,int[]g){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){vr.camGranted=true;vr.camMsg="Camera ON - haat dekhan";startCamera();}else vr.camMsg="Permission na dile haat tracking hobe na - ALLOW button chap din";}
 void releaseCamera(){try{if(cam!=null){cam.setPreviewCallback(null);try{cam.stopPreview();}catch(Exception ignored){}cam.release();}}catch(Exception ignored){}cam=null;}
 synchronized void startCamera(){if(cam!=null||!surfaceReady)return;if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){vr.camGranted=false;return;}vr.camGranted=true;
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
   cam.setPreviewDisplay(camSurface.getHolder()); // REAL surface consumes frames; dummy SurfaceTexture(0) stalls preview -> frozen photo (v10-v13 bug)
   android.hardware.Camera.Size psz=pr.getPreviewSize();int bufLen=psz.width*psz.height*3/2;
   for(int i=0;i<3;i++)cam.addCallbackBuffer(new byte[bufLen]);
   cam.setPreviewCallbackWithBuffer((data,c)->{frameCount++;lastFrameAt=System.currentTimeMillis();fpsCount++;
    if(lastFrameAt-fpsWindowAt>=1000){fpsShown=fpsCount;fpsCount=0;fpsWindowAt=lastFrameAt;}
    try{if(pendFrame==null){pendSize=c.getParameters().getPreviewSize();pendFrame=data.clone();}}catch(Exception ignored){}
    try{c.addCallbackBuffer(data);}catch(Exception ignored){}});
   startFrameWorker();
   cam.startPreview();vr.camMsg=(useFront?"Front":"Back")+" camera ON - baire haat dekhan, button-e dhore rakhun = tap";
  }catch(Exception e){releaseCamera();vr.camMsg="Camera start hocche... retry";if(camRetry<8){camRetry++;vr.postDelayed(()->startCamera(),900);}}}
 void startFrameWorker(){if(frameWorker)return;frameWorker=true;new Thread(()->{while(frameWorker){try{byte[]d=pendFrame;android.hardware.Camera.Size sz=pendSize;if(d!=null){pendFrame=null;makeCamBmp(d,sz);long n=System.currentTimeMillis();if(n-lastAnalyzeAt>130){lastAnalyzeAt=n;vr.analyze(d,sz);}}else Thread.sleep(12);}catch(Exception ignored){}}}).start();}
 void makeCamBmp(byte[]d,android.hardware.Camera.Size sz){long now=System.currentTimeMillis();if(now-camBmpAt<45||sz==null)return;camBmpAt=now;
  try{int W=sz.width,H=sz.height,bw=320,bh=Math.max(120,320*H/W);int[]px=new int[bw*bh];int[]hp=new int[bw*bh];
   for(int y=0;y<bh;y++)for(int x=0;x<bw;x++){int sx=x*W/bw,sy=y*H/bh;int yi=sy*W+sx;int Y=d[yi]&255;
    int uv=W*H+(sy/2)*W+(sx&~1);int V=uv<d.length?(d[uv]&255)-128:0,U=uv+1<d.length?(d[uv+1]&255)-128:0;
    int R=Math.max(0,Math.min(255,(int)(Y+1.402*V))),G=Math.max(0,Math.min(255,(int)(Y-0.344*U-0.714*V))),B=Math.max(0,Math.min(255,(int)(Y+1.772*U)));
    px[y*bw+x]=0xFF000000|(R<<16)|(G<<8)|B;int Cb=U+128,Cr=V+128;boolean skin=Y>28&&Cb>62&&Cb<145&&Cr>112&&Cr<192&&R>=G-8&&R>B&&(R-Math.min(G,B))>8;hp[y*bw+x]=skin?(0xFF000000|(R<<16)|(G<<8)|B):0;}
   Bitmap raw=Bitmap.createBitmap(px,bw,bh,Bitmap.Config.ARGB_8888);
   Matrix m=new Matrix();m.postRotate(camOrient);if(useFront)m.postScale(-1,1);
   camBmp=Bitmap.createBitmap(raw,0,0,bw,bh,m,true);feedMediaPipe(camBmp);Bitmap hraw=Bitmap.createBitmap(hp,bw,bh,Bitmap.Config.ARGB_8888);handBmp=Bitmap.createBitmap(hraw,0,0,bw,bh,m,true);}catch(Exception ignored){}}
 // browser tabs (real WebView, drawn into floating window)
 java.util.ArrayList<WebView>tabs=new java.util.ArrayList<>();java.util.ArrayList<String>tabTitles=new java.util.ArrayList<>();int activeTab=0;Bitmap webBmp=null;long webBmpAt=0;
 WebView makeTab(String url,String title){WebView w=new WebView(this);w.setLayerType(View.LAYER_TYPE_SOFTWARE,null);WebSettings ws=w.getSettings();ws.setJavaScriptEnabled(true);ws.setDomStorageEnabled(true);ws.setLoadWithOverviewMode(true);ws.setUseWideViewPort(true);ws.setBuiltInZoomControls(true);ws.setDisplayZoomControls(false);w.setWebViewClient(new WebViewClient());w.measure(View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(560,View.MeasureSpec.EXACTLY));w.layout(0,0,1000,560);w.loadUrl(url);tabs.add(w);tabTitles.add(title);activeTab=tabs.size()-1;webBmp=null;return w;}
 void ensureTabs(){if(tabs.isEmpty()){makeTab("https://www.google.com","Google");activeTab=0;}}
 Bitmap webBitmap(){try{long now=System.currentTimeMillis();if(webBmp==null||now-webBmpAt>600){if(webBmp==null)webBmp=Bitmap.createBitmap(1000,560,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(webBmp);cv.drawColor(Color.WHITE);if(activeTab<tabs.size())tabs.get(activeTab).draw(cv);webBmpAt=now;}}catch(Exception ignored){}return webBmp;}
 void webTap(float fx,float fy){if(activeTab>=tabs.size())return;WebView w=tabs.get(activeTab);long t=android.os.SystemClock.uptimeMillis();float x=fx*1000,y=fy*560;w.dispatchTouchEvent(MotionEvent.obtain(t,t,MotionEvent.ACTION_DOWN,x,y,0));w.dispatchTouchEvent(MotionEvent.obtain(t,t+60,MotionEvent.ACTION_UP,x,y,0));webBmpAt=0;}
 protected void onResume(){super.onResume();try{if(wake!=null&&!wake.isHeld())wake.acquire(4*60*60*1000L);}catch(Exception ignored){}getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(sm!=null&&gyro!=null)sm.registerListener(this,gyro,SensorManager.SENSOR_DELAY_GAME);vr.running=true;vr.post(()->vr.loop());askCamera();}
 protected void onPause(){super.onPause();try{if(wake!=null&&wake.isHeld())wake.release();}catch(Exception ignored){}releaseCamera();if(sm!=null)sm.unregisterListener(this);vr.running=false;
  getSharedPreferences("vr",0).edit().putString("note",vr.note).putInt("env",vr.env).apply();}
 protected void onDestroy(){releaseCamera();try{for(WebView w:tabs)w.destroy();}catch(Exception ignored){}super.onDestroy();}
 public void onSensorChanged(SensorEvent e){float[]m=new float[9],o=new float[3];SensorManager.getRotationMatrixFromVector(m,e.values);SensorManager.getOrientation(m,o);
  if(!vr.gyroInit){vr.gyroCX=o[0];vr.gyroCY=o[1];vr.gyroInit=true;}
  float dx=o[0]-vr.gyroCX;while(dx>Math.PI)dx-=2*(float)Math.PI;while(dx<-Math.PI)dx+=2*(float)Math.PI;
  float tx=Math.max(-130,Math.min(130,-dx*150f)),ty=Math.max(-70,Math.min(70,(o[1]-vr.gyroCY)*110f));
  if(Math.abs(tx-vr.gyroX)>2)vr.gyroX+=(tx-vr.gyroX)*0.08f;
  if(Math.abs(ty-vr.gyroY)>2)vr.gyroY+=(ty-vr.gyroY)*0.08f;}
 public void onAccuracyChanged(Sensor s,int a){}

 class Btn{RectF r;String id,label;Btn(float x,float y,float w,float h,String i,String l){r=new RectF(x,y,x+w,y+h);id=i;label=l;}}
 class Block{float x,y,v;int c;String ch;Block(float x,int c,String ch){this.x=x;y=-60;v=3+new Random().nextFloat()*3;this.c=c;this.ch=ch;}}

 class VrView extends View{
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);ArrayList<Btn>btns=new ArrayList<>();ArrayList<Block>blocks=new ArrayList<>();
  int env=4,panel=0; //0 home 1 calc 2 notes 3 search 4 game 5 cinema
  boolean stereo=false,running=true,playing=true,camGranted=false,passthrough=true,full=false,twoHands=true;int navSel=0;float hand2X=-1,hand2Y=-1,targetH2X=-1,targetH2Y=-1;long lastHand2At=0;float winScale=1f,pinchDist=0;int clip=0;float lookX,lookY,gyroX,gyroY,wx,wy;
  float headX=0.5f,headY=0.45f,headCX=0.5f,headCY=0.45f,headSens=1.2f,eyeShift=0;byte[]prevFrame=null;Bitmap[]envImgs=new Bitmap[5];RectF webRect=null;float dwellHX,dwellHY;
  float handX=-1,handY=-1,targetHX=-1,targetHY=-1,dispWX=0,dispWY=0,gyroCX=0,gyroCY=0;boolean gyroInit=false;float handSX=-1,handSY=-1,handArea=0,baseArea=0,depth=0.42f,camPanX=0,camPanY=0,panTX=0,panTY=0,pinchShape=0;int[]prevLuma=null;float dotGap=90,pinchAmt=0;long dwellStart=0,lastHandAt=0,pinchAt=0;boolean pinched=false,pinchFired=false;float pinchStartWX,pinchStartWY,pinchStartHX,pinchStartHY;String dwellId="",camMsg="Hand: show hand to camera";
  String calc="0",note="",query="";double acc=0;String op="";
  int score=0,lives=3;long lastSpawn=0,frame=0;float downX,downY,lastTX,lastTY;boolean grabbing=false;float grabDX,grabDY;
  Random rnd=new Random();
  boolean loopOn=false;void loop(){if(loopOn)return;loopOn=true;loopTick();}void loopTick(){if(running){try{frame++;update();invalidate();}catch(Exception ignored){}postDelayed(()->loopTick(),33);}else loopOn=false;}
  VrView(Context c){super(c);setBackgroundColor(Color.TRANSPARENT);env=getSharedPreferences("vr",0).getInt("env",2);passthrough=true;getSharedPreferences("vr",0).edit().putBoolean("passthrough",true).apply(); // v8: camera passthrough is default, no virtual walltwoHands=getSharedPreferences("vr",0).getBoolean("twoHands",true);note=getSharedPreferences("vr",0).getString("note","");headSens=getSharedPreferences("vr",0).getFloat("headSens",1.2f);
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
 void onMpResult(HandLandmarkerResult res){if(res==null||res.landmarks()==null||res.landmarks().isEmpty())return;
  int W=getWidth(),H=getHeight();Bitmap cb=camBmp;if(W==0||H==0||cb==null)return;
  float sc=Math.max((float)W/cb.getWidth(),(float)H/cb.getHeight())*1.05f;
  float iw=cb.getWidth()*sc,ih=cb.getHeight()*sc,ox=(W-iw)/2,oy=(H-ih)/2;
  java.util.List<NormalizedLandmark> lm=res.landmarks().get(0);
  if(lm.size()<21)return;
  NormalizedLandmark tip=lm.get(8),thumb=lm.get(4),wrist=lm.get(0),mcp=lm.get(9);
  float cx=clamp((ox+tip.x()*iw)/W,0.01f,0.99f),cy=clamp((oy+tip.y()*ih)/H,0.01f,0.99f);
  if(targetHX<0||System.currentTimeMillis()-lastHandAt>1500){targetHX=handX=cx;targetHY=handY=cy;}
  else{targetHX+=(cx-targetHX)*0.55f;targetHY+=(cy-targetHY)*0.55f;}
  float palm=(float)Math.hypot(wrist.x()-mcp.x(),wrist.y()-mcp.y());
  float gap=(float)Math.hypot(thumb.x()-tip.x(),thumb.y()-tip.y());
  mpPinchRatio=palm>0.001f?gap/palm:9;mpLiveAt=System.currentTimeMillis();lastHandAt=mpLiveAt;
  camMsg=pinched?"PINCH CLICK":"Angul diye point korun, buro+torjoni pinch = click";
  if(res.landmarks().size()>1&&res.landmarks().get(1).size()>=21){NormalizedLandmark t2=res.landmarks().get(1).get(8);
   float c2x=clamp((ox+t2.x()*iw)/W,0.01f,0.99f),c2y=clamp((oy+t2.y()*ih)/H,0.01f,0.99f);
   if(targetH2X<0){targetH2X=hand2X=c2x;targetH2Y=hand2Y=c2y;}
   else{targetH2X+=(c2x-targetH2X)*0.55f;targetH2Y+=(c2y-targetH2Y)*0.55f;}
   lastHand2At=System.currentTimeMillis();}}
 void analyze(byte[]d,android.hardware.Camera.Size s){if(d==null||s==null)return;try{int W=s.width,H=s.height;
   int GW=40,GH=30;int[]grid=new int[GW*GH];int step=6;
   for(int y=0;y<H;y+=step)for(int x=0;x<W;x+=step){int yi=y*W+x;int Y=d[yi]&255;
    int uv=W*H+(y/2)*W+(x&~1);if(uv+1>=d.length)continue;int V=(d[uv]&255)-128,U=(d[uv+1]&255)-128;
    int Cb=U+128,Cr=V+128;
    int R=(int)(Y+1.402*V),G=(int)(Y-0.344*U-0.714*V),B=(int)(Y+1.772*U);
    boolean skin=Y>28&&Cb>62&&Cb<145&&Cr>112&&Cr<192&&R>=G-8&&R>B&&(R-Math.min(G,B))>8;
    if(!skin)continue;
    int diff=prevFrame!=null&&yi<prevFrame.length?Math.abs(Y-(prevFrame[yi]&255)):0;
    int wgt=diff>18?3:1; // moving skin weighted, static hand still counts
    int gx=Math.min(GW-1,x*GW/W),gy=Math.min(GH-1,y*GH/H);
    grid[gy*GW+gx]+=wgt;}
   // camera-motion optical flow (no gyro needed): block-match luma grid, screens stay world-locked
   int[]luma=new int[GW*GH];int[]cnt=new int[GW*GH];
   for(int y=0;y<H;y+=step)for(int x=0;x<W;x+=step){int gx=Math.min(GW-1,x*GW/W),gy=Math.min(GH-1,y*GH/H);luma[gy*GW+gx]+=d[y*W+x]&255;cnt[gy*GW+gx]++;}
   for(int i=0;i<luma.length;i++)if(cnt[i]>0)luma[i]/=cnt[i];
   if(prevLuma!=null){int bestErr=Integer.MAX_VALUE,bdx=0,bdy=0,err0=Integer.MAX_VALUE;
    for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){int err=0,n=0;
     for(int gy=4;gy<GH-4;gy+=2)for(int gx=4;gx<GW-4;gx+=2){err+=Math.abs(luma[gy*GW+gx]-prevLuma[(gy+dy)*GW+gx+dx]);n++;}
     err/=Math.max(1,n);if(dx==0&&dy==0)err0=err;if(err<bestErr){bestErr=err;bdx=dx;bdy=dy;}}
    if((bdx!=0||bdy!=0)&&bestErr<err0-2){ // scene shifted bdx in frame -> fixed screens shift same way on display
     float[]sc=toScreen(0.5f+bdx/(float)GW,0.5f+bdy/(float)GH);float[]sc0=toScreen(0.5f,0.5f);
     panTX=clamp(panTX+(sc[0]-sc0[0])*getWidth()*2.2f,-520,520);
     panTY=clamp(panTY+(sc[1]-sc0[1])*getHeight()*2.2f,-260,260);}}
   prevLuma=luma;
   if(prevFrame==null||prevFrame.length<d.length)prevFrame=new byte[d.length];
   System.arraycopy(d,0,prevFrame,0,d.length);
   // densest 5x5 neighbourhood = hand blob (rejects scattered skin-colour background)
   int best=0,bx=0,by=0;
   for(int gy=2;gy<GH-2;gy++)for(int gx=2;gx<GW-2;gx++){int sum=0;
    for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++)sum+=grid[(gy+j)*GW+gx+i];
    if(sum>best){best=sum;bx=gx;by=gy;}}
   int best2=0,bx2=0,by2=0;
   for(int gy=2;gy<GH-2;gy++)for(int gx=2;gx<GW-2;gx++){if(Math.hypot(gx-bx,gy-by)<9)continue;int sum=0;
    for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++)sum+=grid[(gy+j)*GW+gx+i];
    if(sum>best2){best2=sum;bx2=gx;by2=gy;}}
   boolean mpLive=System.currentTimeMillis()-mpLiveAt<1200;
   if(!mpLive&&twoHands&&best2>55){float[]sc2=toScreen((bx2+0.5f)/GW,(by2+0.5f)/GH);
    float cx2=clamp(sc2[0],0.02f,0.98f),cy2=clamp(sc2[1],0.02f,0.98f);
    if(targetH2X<0||System.currentTimeMillis()-lastHand2At>2000){targetH2X=hand2X=cx2;targetH2Y=hand2Y=cy2;}
    else{targetH2X+=(cx2-targetH2X)*0.35f;targetH2Y+=(cy2-targetH2Y)*0.35f;}
    lastHand2At=System.currentTimeMillis();}
   else if(System.currentTimeMillis()-lastHand2At>1500){hand2X=-1;targetH2X=-1;}
   if(!mpLive&&best>18){float sw=0,sx2=0,sy2=0;
    for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){int w2=grid[(by+j)*GW+bx+i];sw+=w2;sx2+=w2*(bx+i+0.5f);sy2+=w2*(by+j+0.5f);}
    float fx=(sx2/Math.max(1,sw))/GW,fy=(sy2/Math.max(1,sw))/GH;
    float[]sc=toScreen(fx,fy);float cx=clamp(sc[0],0.02f,0.98f),cy=clamp(sc[1],0.02f,0.98f);
    if(targetHX<0||System.currentTimeMillis()-lastHandAt>2000){targetHX=handX=cx;targetHY=handY=cy;}
    else{float dd=(float)Math.hypot(cx-targetHX,cy-targetHY);
     if(dd>0.012f){targetHX+=(cx-targetHX)*0.35f;targetHY+=(cy-targetHY)*0.35f;}} // deadzone+lowpass: no jitter
    handArea=handArea==0?best:handArea*0.7f+best*0.3f;if(baseArea==0)baseArea=best;
    {int mnx=GW,mxx=0,mny=GH,mxy=0,skinN=0; // pinch shape: open hand = spread fingers (low fill), pinch = compact (high fill)
     for(int gy2=Math.max(0,by-6);gy2<=Math.min(GH-1,by+6);gy2++)for(int gx2=Math.max(0,bx-6);gx2<=Math.min(GW-1,bx+6);gx2++)
      if(grid[gy2*GW+gx2]>0){skinN++;mnx=Math.min(mnx,gx2);mxx=Math.max(mxx,gx2);mny=Math.min(mny,gy2);mxy=Math.max(mxy,gy2);}
     float fill=skinN/Math.max(1f,(mxx-mnx+1)*(mxy-mny+1));
     pinchShape=pinchShape==0?fill:pinchShape*0.65f+fill*0.35f;}
    if(!pinched)baseArea=baseArea*0.998f+best*0.002f;
    lastHandAt=System.currentTimeMillis();
    camMsg=pinched?"PINCH - haat narale window sorbe":"Dure screen-e angul pinch = click · camera ghurale screen room-e thakbe";
   }else if(!mpLive&&camGranted&&System.currentTimeMillis()-lastHandAt>1500){handX=-1;targetHX=-1;camMsg="Back camera-r samne dure haat dekhan (alo-te)";}
  }catch(Exception ignored){}}
 void update(){
   if(targetHX>=0&&handX>=0){float dx=targetHX-handX,dy=targetHY-handY;float d=(float)Math.hypot(dx,dy);
    if(d>0.003f){float step=Math.min(d,0.028f);handX+=dx/d*step*Math.min(1,d*14);handY+=dy/d*step*Math.min(1,d*14);}}
   dispWX+=(wx-dispWX)*0.18f;dispWY+=(wy-dispWY)*0.18f;camPanX+=(panTX-camPanX)*0.22f;camPanY+=(panTY-camPanY)*0.22f;panTX*=0.995f;panTY*=0.995f; // slow drift back to centre
   if(targetH2X>=0&&hand2X>=0){hand2X+=(targetH2X-hand2X)*0.4f;hand2Y+=(targetH2Y-hand2Y)*0.4f;}
   boolean handLive=handX>=0&&System.currentTimeMillis()-lastHandAt<1500;
   // one-dot dwell click (backup to pinch)
   if(handLive&&getWidth()>0){Btn hov=null;float hx2=handX*getWidth(),hy2=handY*getHeight();
    if(hand2X>=0&&System.currentTimeMillis()-lastHand2At<1500){for(Btn b:btns)if(b.r.contains(hand2X*getWidth(),hand2Y*getHeight())){hx2=hand2X*getWidth();hy2=hand2Y*getHeight();}}
    for(Btn b:btns){RectF ir=new RectF(b.r);ir.inset(-26,-26);if(ir.contains(hx2,hy2))hov=b;}
    if(hov!=null){if(!hov.id.equals(dwellId)){dwellId=hov.id;dwellStart=System.currentTimeMillis();}
     else if(System.currentTimeMillis()-dwellStart>450){dwellId="";dwellStart=System.currentTimeMillis()+900;dwellHX=hx2;dwellHY=hy2;action(hov.id);}}
    else dwellId="";}
   // two dots: gap shrinks as hand comes closer (blob grows). Merge = pinch connect.
   float ratio=(handLive&&baseArea>0)?handArea/baseArea:1f;
   boolean mpLive=System.currentTimeMillis()-mpLiveAt<1200;
   pinchAmt=mpLive?clamp((0.62f-mpPinchRatio)/0.34f,0f,1f)
     :clamp(Math.max((ratio-1.3f)/0.6f,(pinchShape-0.72f)/0.14f),0f,1f);
   dotGap=96f-(96f-14f)*pinchAmt;
   boolean nowPinch=handLive&&(mpLive?(pinched?mpPinchRatio<0.55f:mpPinchRatio<0.42f):pinchAmt>0.85f);
   if(nowPinch&&!pinched){pinched=true;pinchAt=System.currentTimeMillis();
    pinchStartWX=wx;pinchStartWY=wy;pinchStartHX=handX*getWidth();pinchStartHY=handY*getHeight();
    // point-and-pinch: if dots are over a button, click it (Quest style)
    Btn hov=null;for(Btn b:btns){RectF ir=new RectF(b.r);ir.inset(-26,-26);if(ir.contains(handX*getWidth(),handY*getHeight()))hov=b;}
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
 float trS=1,trX=0,trY=0;volatile long mpLiveAt=0;volatile float mpPinchRatio=9;
  void addBtn(float x,float y,float w,float h,String id,String label){btns.add(new Btn(trX+x*trS,trY+y*trS,w*trS,h*trS,id,label));}
  float clamp(float v,float a,float b){return Math.max(a,Math.min(b,v));}
  float worldX(){return gyroX*headSens+camPanX;} // world-locked far screens: camera/head move -> screens shift opposite, parallax vs near hand
  float worldY(){return gyroY*headSens+camPanY;}
  void slash(float x,float y){Iterator<Block>it=blocks.iterator();while(it.hasNext()){Block bl=it.next();
   if(Math.hypot(bl.x-x,bl.y-y)<70){it.remove();score+=10;}}}
  protected void onDraw(Canvas c){super.onDraw(c);btns.clear();try{drawAll(c);}catch(Exception ignored){}}
  void drawAll(Canvas c){eyeShift=0;scene(c,getWidth(),getHeight());}
  void scene(Canvas c,int W,int H){float ox=lookX,oy=lookY;
   if(passthrough){ // live camera is the SurfaceView BEHIND this transparent view (realtime hardware preview)
    if(cam==null){p.setColor(0xFF05070F);c.drawRect(0,0,W,H,p);text(c,camGranted?"CAMERA STARTING...":"CAMERA OFF",W/2,H/2,44,0xFF00E5FF,true);}
    else{p.setColor(0x18000000);c.drawRect(0,0,W,H,p);
     text(c,"CAM LIVE "+fpsShown+"fps",W-16,34,20,0xFF69F0AE,true);}}
   else drawEnv(c,W,H,ox,oy);
   // curved vignette = 3D depth feel
   p.setShader(new RadialGradient(W/2f,H/2f,Math.max(W,H)*0.72f,0x00000000,0x66000000,Shader.TileMode.CLAMP));
   c.drawRect(0,0,W,H,p);p.setShader(null);
   if(!camGranted)btn(c,W/2-240,H-150,480,64,"camperm","CAMERA ALLOW KORUN");
   else text(c,camMsg,W/2,H-26,22,0xDDFFFFFF,true);
   if(panel==4){topBar(c,W,H);game(c,W,H);}
   else{ // FAR 3D screens: virtual 1600x760 stage scaled down, room visible all around, hand overlay drawn after (front)
    float VW=1600,VH=760;trS=Math.min(W/VW,H/VH)*(0.36f+depth*0.42f);
    trX=(W-VW*trS)/2;trY=(H-VH*trS)/2;
    c.save();c.translate(trX,trY);c.scale(trS,trS);
    if(panel!=0)topBar(c,(int)VW,(int)VH);
    if(panel==0)home(c,(int)VW,(int)VH);else if(panel==1)calcPanel(c,(int)VW,(int)VH);
    else if(panel==2)keyboard(c,(int)VW,(int)VH,false);else if(panel==3)keyboard(c,(int)VW,(int)VH,true);
    else if(panel==6)browser(c,(int)VW,(int)VH);else if(panel==7)appsPanel(c,(int)VW,(int)VH);
    else if(panel==8)libraryPanel(c,(int)VW,(int)VH);else if(panel==9)storePanel(c,(int)VW,(int)VH);
    else if(panel==10)settingsPanel(c,(int)VW,(int)VH);else cinema(c,(int)VW,(int)VH);
    c.restore();trS=1;trX=0;trY=0;}
   drawHandOverlay(c,W,H);drawHand(c,W,H);
  }
  void drawHandOverlay(Canvas c,int W,int H){Bitmap hb=handBmp;if(hb==null||!passthrough)return;
   float sc=Math.max((float)W/hb.getWidth(),(float)H/hb.getHeight())*1.05f;float iw=hb.getWidth()*sc,ih=hb.getHeight()*sc;
   RectF dst=new RectF((W-iw)/2,(H-ih)/2,(W+iw)/2,(H+ih)/2);Paint fp=new Paint(Paint.FILTER_BITMAP_FLAG);
   if((handX>=0&&System.currentTimeMillis()-lastHandAt<1800)||(hand2X>=0&&System.currentTimeMillis()-lastHand2At<1800))c.drawBitmap(hb,null,dst,fp);}
  void drawHand(Canvas c,int W,int H){ // ONE dot, FRONT layer (big parallax), tabs behind
   if(handX<0)return;float hx=handX*W+eyeShift*1.7f,hy=handY*H;
   float pr=0;if(!dwellId.isEmpty())pr=Math.min(1,(System.currentTimeMillis()-dwellStart)/600f);
   p.setColor(0x5500E5FF);c.drawCircle(hx,hy,74,p);p.setColor(0x3300E5FF);c.drawCircle(hx,hy,52,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(0xAAFFFFFF);
   c.drawCircle(hx,hy,42,p);
   if(pr>0){p.setColor(0xFFFF2D20);p.setStrokeWidth(8);
    c.drawArc(new RectF(hx-42,hy-42,hx+42,hy+42),-90,360*pr,false,p);}
   p.setStyle(Paint.Style.FILL);
   p.setColor(pinched?0xFFFF2D20:0xFF00E5FF);c.drawCircle(hx,hy,pinched?26:20,p);
   p.setColor(Color.WHITE);c.drawCircle(hx,hy,8,p);text(c,"HAND",hx,hy+82,24,0xFF00E5FF,true);
   if(pinched)text(c,"PINCH",hx,hy-66,26,0xFFFF2D20,true);drawHand2(c,W,H);}
  void drawHand2(Canvas c,int W,int H){if(hand2X<0||System.currentTimeMillis()-lastHand2At>1500)return;
   float hx=hand2X*W,hy=hand2Y*H;p.setColor(0x55FFC400);c.drawCircle(hx,hy,64,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(0xAAFFFFFF);c.drawCircle(hx,hy,38,p);p.setStyle(Paint.Style.FILL);
   p.setColor(0xFFFFC400);c.drawCircle(hx,hy,18,p);p.setColor(Color.WHITE);c.drawCircle(hx,hy,7,p);
   text(c,"HAND 2",hx,hy+76,23,0xFFFFC400,true);}
  void topBar(Canvas c,int W,int H){
   float bw=Math.min(1500,W-120),bx=(W-bw)/2,by=26,bh=72;
   Path path=new Path();path.moveTo(bx+36,by);path.quadTo(W/2,by-22,bx+bw-36,by);
   path.quadTo(bx+bw+18,by+bh/2,bx+bw-36,by+bh);path.quadTo(W/2,by+bh+18,bx+36,by+bh);
   path.quadTo(bx-18,by+bh/2,bx+36,by);path.close();
   p.setColor(0xD9141B2E);c.drawPath(path,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0x884FC3F7);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);
   String[][]nav={{"navhome","⌂ Home"},{"navgames","🎮 Games"},{"navapps","▦ Apps"},{"navlibrary","▤ Library"},{"navstore","🛍 Store"},{"navsettings","⚙ Settings"}};
   float nw=(bw-300)/6;
   for(int i=0;i<6;i++){float nx=bx+18+i*nw;
    if(navSel==i){p.setColor(0xFF1565FF);c.drawRoundRect(new RectF(nx,by+10,nx+nw-10,by+bh-8),24,24,p);}
    addBtn(nx,by+6,nw-10,bh-12,nav[i][0],"");
    text(c,nav[i][1],nx+(nw-10)/2,by+bh/2+11,Math.min(30,nw/5.2f),Color.WHITE,true);}
   text(c,"≋  "+new SimpleDateFormat("h:mm",Locale.ENGLISH).format(new Date()),bx+bw-210,by+bh/2+11,30,Color.WHITE,false);
   p.setColor(0xFF37474F);c.drawCircle(bx+bw-52,by+bh/2,27,p);text(c,"◉",bx+bw-52,by+bh/2+11,30,Color.WHITE,true);}
  void panelCard(Canvas c,float x,float y,float w,float h,float tilt){
   float ins=Math.abs(tilt)>0?h*0.11f:0; // side screens angled away in 3D // side panels curve away: outer edge shorter
   float tl=tilt<0?ins:0,tr=tilt>0?ins:0;
   Path pp=new Path();pp.moveTo(x+30,y+tl);pp.quadTo(x+w/2,y-14,x+w-30,y+tr);
   pp.quadTo(x+w+10,y+h/2,x+w-30,y+h-tr);pp.quadTo(x+w/2,y+h+14,x+30,y+h-tl);
   pp.quadTo(x-10,y+h/2,x+30,y+tl);pp.close();
   c.save();c.translate(10,24);p.setColor(0x55000000);c.drawPath(pp,p);c.restore();
   p.setColor(0xE6131826);c.drawPath(pp,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0x664FC3F7);
   c.drawPath(pp,p);p.setStyle(Paint.Style.FILL);}
  void tile(Canvas c,float x,float y,float w,float h,String id,String label,int col,int img){
   addBtn(x,y,w,h,id,label);
   if(img>=0&&envImgs[img]!=null){c.save();Path cp=new Path();cp.addRoundRect(new RectF(x,y,x+w,y+h),20,20,Path.Direction.CW);c.clipPath(cp);
    c.drawBitmap(envImgs[img],null,new RectF(x,y,x+w,y+h),p);p.setColor(0x33000000);c.drawRect(x,y,x+w,y+h,p);c.restore();}
   else{p.setColor(col);c.drawRoundRect(new RectF(x,y,x+w,y+h),20,20,p);}
   text(c,label,x+w/2,y+h-16,Math.min(26,w/6f),Color.WHITE,true);}
  void home(Canvas c,int W,int H){
   // Mockup layout: left Quick Launch | center hero+Continue Playing | right Store Picks, far & clear
   float gap=64,totalW=1510; float lw=282,cw=818,rw=282;
   float lx=(W-totalW)/2+worldX()*0.45f,cx=lx+lw+gap+worldX()*0.55f,rx=cx+cw+gap+worldX()*0.45f; // layered parallax = 3D depth
   float y=58+worldY(),ph=H-128;
   // floor glow/shadow under far screens (anchored in room)
   p.setColor(0x3300E5FF);c.drawOval(new RectF((W-totalW)/2+worldX()*0.8f,y+ph+6,(W+totalW)/2+worldX()*0.8f,y+ph+44),p);
   // LEFT Quick Launch (angled/curved away)
   panelCard(c,lx,y+54,lw,ph-108,-1);
   p.setColor(0xFF37474F);c.drawCircle(lx+52,y+78,30,p);text(c,"A",lx+52,y+90,34,Color.WHITE,true);
   text(c,"Quick Launch",lx+28,y+150,30,Color.WHITE,false);
   String[][]ql={{"navgames","🎮  Games"},{"navapps","▦  Apps"},{"cinema","▶  Media"},{"browser","◎  Browser"}};
   for(int i=0;i<4;i++){float ry=y+168+i*82;
    p.setColor(0x33FFFFFF);c.drawRoundRect(new RectF(lx+20,ry,lx+lw-20,ry+68),20,20,p);
    addBtn(lx+20,ry,lw-40,68,ql[i][0],"");
    text(c,ql[i][1],lx+40,ry+45,28,Color.WHITE,false);text(c,"›",lx+lw-48,ry+50,34,0xFFB0BEC5,true);}
   text(c,"Friends",lx+28,y+168+4*82+36,28,Color.WHITE,false);
   text(c,"See All ›",lx+lw-28,y+168+4*82+36,22,0xFFB0BEC5,true);
   String[][]fr={{"Maya","In Horizon"},{"Jordan","In Beat Saber"},{"Sam","Away"}};
   for(int i=0;i<2;i++){float ry=y+168+4*82+54+i*78;if(ry+70>y+ph-30)break;
    p.setColor(new int[]{0xFF8E24AA,0xFF1565C0,0xFF2E7D32}[i]);c.drawCircle(lx+56,ry+32,28,p);
    p.setColor(0xFF00E676);c.drawCircle(lx+76,ry+54,8,p);
    text(c,fr[i][0],lx+100,ry+30,28,Color.WHITE,false);
    text(c,fr[i][1],lx+100,ry+60,21,0xFF69F0AE,false);
    text(c,"+",lx+lw-44,ry+44,32,0xFFB0BEC5,true);}
   // CENTER big panel
   panelCard(c,cx,y,cw,ph,0);
   // nav pill inside center (mockup)
   float navY=y+22,navH=62;
   p.setColor(0x66000000);c.drawRoundRect(new RectF(cx+26,navY,cx+cw-26,navY+navH),navH/2,navH/2,p);
   String[][]nav={{"navhome","⌂ Home"},{"navgames","🎮 Games"},{"navapps","▦ Apps"},{"navlibrary","▤ Library"},{"navstore","🛍 Store"},{"navsettings","⚙ Settings"}};
   float nw=(cw-52)/6;
   for(int i=0;i<6;i++){float nx=cx+26+i*nw;
    if(navSel==i){p.setColor(Color.WHITE);c.drawRoundRect(new RectF(nx+6,navY+7,nx+nw-6,navY+navH-7),26,26,p);}
    addBtn(nx,navY,nw,navH,nav[i][0],"");
    text(c,nav[i][1],nx+nw/2,navY+navH/2+11,Math.min(27,nw/6.4f),navSel==i?Color.BLACK:Color.WHITE,true);}
   // hero
   float hy=navY+navH+18,hh=ph*0.42f;
   c.save();Path hp2=new Path();hp2.addRoundRect(new RectF(cx+26,hy,cx+cw-26,hy+hh),24,24,Path.Direction.CW);c.clipPath(hp2);
   if(envImgs[2]!=null)c.drawBitmap(envImgs[2],null,new RectF(cx+26,hy,cx+cw-26,hy+hh),p);
   p.setColor(0x55000000);c.drawRect(cx+26,hy,cx+cw-26,hy+hh,p);c.restore();
   text(c,new SimpleDateFormat("EEEE, MMM d",Locale.ENGLISH).format(new Date()),cx+52,hy+48,25,0xDDFFFFFF,false);
   int hr=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
   text(c,(hr<12?"Good morning":hr<18?"Good afternoon":"Good evening")+", AZAD",cx+52,hy+102,50,Color.WHITE,false);
   text(c,"Pick up where you left off.",cx+52,hy+142,27,0xDDFFFFFF,false);
   text(c,"PIXEL VR WORLD",cx+52,hy+hh-118,42,Color.WHITE,false);
   text(c,"Continue your adventure",cx+52,hy+hh-80,26,0xDDFFFFFF,false);
   p.setColor(Color.WHITE);c.drawRoundRect(new RectF(cx+52,hy+hh-64,cx+222,hy+hh-10),27,27,p);
   addBtn(cx+52,hy+hh-64,170,54,"game","");
   text(c,"▶  Play",cx+137,hy+hh-28,30,Color.BLACK,true);
   p.setColor(0x88FFFFFF);c.drawRoundRect(new RectF(cx+250,hy+hh-24,cx+cw-52,hy+hh-18),3,3,p);
   p.setColor(Color.WHITE);c.drawRoundRect(new RectF(cx+250,hy+hh-24,cx+250+(cw-302)*0.35f,hy+hh-18),3,3,p);
   // Continue Playing row
   float cy2=hy+hh+52;
   text(c,"Continue Playing",cx+40,cy2,32,Color.WHITE,false);
   text(c,"See All ›",cx+cw-40,cy2,24,0xFFB0BEC5,true);
   String[][]cp={{"game","Beat Saber","Rhythm • 2h ago"},{"game","Thrill Boxing","Boxing • Yesterday"},{"cinema","Real VR Fishing","Fishing • 3d ago"},{"browser","Horizon Worlds","Social • Last week"}};
   float tw=(cw-80-54)/4,th=Math.max(86,y+ph-cy2-112);
   for(int i=0;i<4;i++){float tx=cx+40+i*(tw+18);
    tile(c,tx,cy2+22,tw,th,cp[i][0],"",0xFF1E2A38,new int[]{3,4,1,2}[i]);
    text(c,cp[i][1],tx,cy2+22+th+34,25,Color.WHITE,false);
    text(c,cp[i][2],tx,cy2+22+th+64,20,0xFF90A4AE,false);}
   // RIGHT Store Picks (angled/curved away)
   panelCard(c,rx,y+54,rw,ph-108,1);
   text(c,"≋  "+new SimpleDateFormat("h:mm",Locale.ENGLISH).format(new Date()),rx+rw-28,y+66,26,Color.WHITE,true);
   text(c,"Store Picks",rx+28,y+128,30,Color.WHITE,false);
   text(c,"More ›",rx+rw-28,y+128,22,0xFFB0BEC5,true);
   float cardH=(ph-360)/3;
   String[][]sp={{"game","Population: ONE","Battle Royale • Free"},{"game","I Expect You To Die 3","Escape • $14.99"},{"navstore","Dead by Daylight VR","Upcoming • May 20"}};
   for(int i=0;i<3;i++){float ry=y+150+i*(cardH+52);if(i==2)text(c,"Upcoming",rx+28,ry-16,26,Color.WHITE,false);
    tile(c,rx+24,ry,rw-48,cardH,sp[i][0],"",0xFF1E2A38,new int[]{0,3,4}[i]);
    text(c,sp[i][1],rx+28,ry+cardH+34,24,Color.WHITE,false);
    text(c,sp[i][2],rx+28,ry+cardH+62,20,0xFF90A4AE,false);}
  }
  void appsPanel(Canvas c,int W,int H){float pw=Math.min(1200,W-160),ph=Math.min(540,H-280),x=(W-pw)/2+worldX(),y=160+worldY();
   panelCard(c,x,y,pw,ph,0);text(c,"Apps",x+40,y+64,40,Color.WHITE,false);
   String[][]a={{"browser","◎ Browser"},{"youtube","▶ YouTube"},{"netflix","N Netflix"},{"spotify","♫ Spotify"},{"calc","Calculator"},{"notes","Notes"},{"search","Search"},{"cinema","Cinema"},{"game","Beat Slice"},{"navsettings","Settings"}};
   float tw=(pw-80-48)/5,th=(ph-190)/2;
   for(int i=0;i<10;i++)tile(c,x+40+(i%5)*(tw+12),y+96+(i/5)*(th+16),tw,th,a[i][0],a[i][1],0xFF1E2A38,-1);}
  void libraryPanel(Canvas c,int W,int H){float pw=Math.min(1200,W-160),ph=Math.min(540,H-280),x=(W-pw)/2+worldX(),y=160+worldY();
   panelCard(c,x,y,pw,ph,0);text(c,"Library",x+40,y+64,40,Color.WHITE,false);
   String[][]a={{"game","Beat Slice"},{"cinema","Cinema Hall"},{"browser","Browser"},{"notes","My Notes"},{"search","Search"}};
   float tw=(pw-80-48)/5;for(int i=0;i<5;i++)tile(c,x+40+i*(tw+12),y+110,tw,ph-220,a[i][0],a[i][1],0xFF1E2A38,i%5);}
  void storePanel(Canvas c,int W,int H){float pw=Math.min(1200,W-160),ph=Math.min(540,H-280),x=(W-pw)/2+worldX(),y=160+worldY();
   panelCard(c,x,y,pw,ph,0);text(c,"Store",x+40,y+64,40,Color.WHITE,false);
   text(c,"Free demo apps - tap to open",x+40,y+108,26,0xFFB0BEC5,false);
   String[][]a={{"game","Beat Slice  FREE"},{"cinema","Cinema  FREE"},{"browser","Browser  FREE"}};
   float tw=(pw-80-24)/3;for(int i=0;i<3;i++)tile(c,x+40+i*(tw+12),y+140,tw,ph-260,a[i][0],a[i][1],0xFF1E2A38,(i+2)%5);}
  void settingsPanel(Canvas c,int W,int H){float pw=Math.min(980,W-160),ph=Math.min(560,H-270),x=(W-pw)/2+worldX(),y=150+worldY();
   panelCard(c,x,y,pw,ph,0);text(c,"⚙ Settings",x+40,y+64,40,Color.WHITE,false);
   text(c,"Background / Wall",x+40,y+122,28,0xFFB0BEC5,false);
   btn(c,x+40,y+140,(pw-96)/2,62,"wallvirtual",passthrough?"○ Virtual Wall":"● Virtual Wall");
   btn(c,x+56+(pw-96)/2,y+140,(pw-96)/2,62,"wallcamera",passthrough?"● Camera World":"○ Camera World");
   text(c,"Virtual environment",x+40,y+248,28,0xFFB0BEC5,false);
   String[]envs={"Room","Snow","Sunset","Space","Cinema"};
   for(int i=0;i<5;i++)btn(c,x+40+i*((pw-80)/5),y+266,(pw-80)/5-10,54,"env"+i,(env==i&&!passthrough?"● ":"")+envs[i]);
   text(c,"Hand & camera",x+40,y+372,28,0xFFB0BEC5,false);
   btn(c,x+40,y+390,(pw-112)/3,58,"handmode",twoHands?"● Two Hands":"● One Hand");
   btn(c,x+56+(pw-112)/3,y+390,(pw-112)/3,58,"camside",useFront?"Camera: FRONT":"Camera: BACK");
   btn(c,x+72+2*(pw-112)/3,y+390,(pw-112)/3,58,"depthcycle","Tab Depth "+Math.round(depth*100)+"%");
   btn(c,x+40,y+ph-76,220,54,"sizeplus","Window +");btn(c,x+276,y+ph-76,220,54,"sizeminus","Window −");
   btn(c,x+512,y+ph-76,220,54,"headcal","◎ Recenter");}
 void calcPanel(Canvas c,int W,int H){float pw=520,ph=430,x=(W-pw)/2+dispWX+worldX(),y=130+dispWY+worldY();glass(c,x,y,pw,ph);
   text(c,calc,x+pw-36,y+70,52,Color.WHITE,true);
   String[]ks={"7","8","9","/","4","5","6","*","1","2","3","-","0","C","=","+"};
   for(int i=0;i<16;i++)btn(c,x+28+(i%4)*118,y+100+(i/4)*76,104,62,"k"+ks[i],ks[i]);}
  void keyboard(Canvas c,int W,int H,boolean search){float pw=Math.min(980,W-100),x=(W-pw)/2+dispWX+worldX(),y=140+dispWY+worldY();glass(c,x,y,pw,360);
   text(c,search?"Search":"Notes",(float)x+34,y+56,36,Color.WHITE,false);
   text(c,search?query+"|":note+"|",x+34,y+112,32,0xFF00E5FF,false);
   String[]rows={"QWERTYUIOP","ASDFGHJKL","ZXCVBNM"};
   for(int r=0;r<3;r++)for(int i=0;i<rows[r].length();i++)
    btn(c,x+34+i*((pw-68)/10),y+140+r*62,(pw-68)/10-8,50,"t"+rows[r].charAt(i),""+rows[r].charAt(i));
   btn(c,x+34,y+326,180,44,"bsp","⌫");btn(c,x+230,y+326,260,44,"space","SPACE");
   if(search)btn(c,x+pw-220,y+326,186,44,"go","GO →");}
  void browser(Canvas c,int W,int H){ensureTabs();
   float pw=full?W-40:Math.min(1080,W-90)*winScale*depth/0.72f,ph=full?H-260:Math.min(430,H-320)*winScale*depth/0.72f,x=(W-pw)/2+(full?0:dispWX+worldX()),y=full?120:140+dispWY+worldY();
   glass(c,x-14,y-64,pw+28,ph+86);
   for(int i=0;i<tabs.size()&&i<4;i++)btn(c,x+i*196,y-56,186,48,"tab"+i,(i==activeTab?"● ":"")+tabTitles.get(i));
   btn(c,x+Math.min(tabs.size(),4)*196,y-56,90,48,"newtab","+ TAB");
   btn(c,x+pw-286,y-56,86,48,"webback","←");btn(c,x+pw-192,y-56,86,48,"webreload","↻");btn(c,x+pw-98,y-56,86,48,"closetab","✕");
   webRect=new RectF(trX+x*trS,trY+y*trS,trX+(x+pw)*trS,trY+(y+ph)*trS);
   c.save();c.clipRect(webRect);c.drawBitmap(webBitmap(),null,webRect,p);c.restore();
   addBtn(x,y,pw,ph,"webtap",""); // hand dwell tap inside page (invisible)
   btn(c,x+pw+22,y+80,64,90,"scrollup","▲");btn(c,x+pw+22,y+190,64,90,"scrolldown","▼");}
  void game(Canvas c,int W,int H){text(c,"BEAT SLICE  Score "+score+"   Lives "+lives,44,160,38,Color.WHITE,false);
   text(c,"Slash blocks with hand / finger swipe",44,200,26,0xFFB0BEC5,false);
   for(Block bl:blocks){p.setColor(bl.c);c.drawRoundRect(new RectF(bl.x-42,bl.y-42,bl.x+42,bl.y+42),18,18,p);
    text(c,bl.ch,bl.x,bl.y+16,42,Color.BLACK,true);}}
  void cinema(Canvas c,int W,int H){
   // curved screen: arc-ish trapezoid with animated clip inside
   float sw=(full?W-40:Math.min(980,W-160)*winScale),sh=sw*0.52f,x=(W-sw)/2+dispWX+worldX(),y=130+dispWY+worldY();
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
  void glass(Canvas c,float x,float y,float w,float h){p.setColor(0xA6121A26);c.drawRoundRect(new RectF(x,y,x+w,y+h),32,32,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0x6600E5FF);c.drawRoundRect(new RectF(x,y,x+w,y+h),32,32,p);p.setStyle(Paint.Style.FILL);}
  void curvedGlass(Canvas c,float x,float y,float w,float h){ // 3D curved panel: top/bottom arcs bow toward viewer
   Path path=new Path();float bow=Math.min(46,h*0.09f);
   path.moveTo(x+34,y);path.quadTo(x+w/2,y-bow,x+w-34,y);
   path.quadTo(x+w+bow*0.5f,y+h/2,x+w-34,y+h);
   path.quadTo(x+w/2,y+h+bow,x+34,y+h);
   path.quadTo(x-bow*0.5f,y+h/2,x+34,y);path.close();
   p.setColor(0xB3121A26);c.drawPath(path,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0x9900E5FF);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
  void text(Canvas c,String s,float x,float y,float sz,int col,boolean center){
   p.setColor(col);p.setTextSize(sz);p.setFakeBoldText(true);p.setTextAlign(center?Paint.Align.CENTER:Paint.Align.LEFT);
   c.drawText(s,x,y,p);p.setTextAlign(Paint.Align.LEFT);p.setFakeBoldText(false);}
  void btn(Canvas c,float x,float y,float w,float h,String id,String label){
   if(h<=0)return;addBtn(x,y,w,h,id,label);p.setColor(0xCC1E2A38);
   c.drawRoundRect(new RectF(x,y,x+w,y+h),h/2,h/2,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
   p.setColor(0x5500E5FF);c.drawRoundRect(new RectF(x,y,x+w,y+h),h/2,h/2,p);p.setStyle(Paint.Style.FILL);
   text(c,label,x+w/2,y+h/2+10,Math.min(28,w/6+12),Color.WHITE,true);}
  void action(String id){try{
   if(id.equals("navhome")){navSel=0;panel=0;}
   else if(id.equals("navgames")){navSel=1;panel=0;}
   else if(id.equals("navapps")){navSel=2;panel=7;}
   else if(id.equals("navlibrary")){navSel=3;panel=8;}
   else if(id.equals("navstore")){navSel=4;panel=9;}
   else if(id.equals("navsettings")){navSel=5;panel=10;}
   else if(id.equals("wallvirtual")){passthrough=false;camSurface.setVisibility(View.INVISIBLE);getSharedPreferences("vr",0).edit().putBoolean("passthrough",false).apply();camMsg="Virtual Wall ON";}
   else if(id.equals("wallcamera")){passthrough=true;camSurface.setVisibility(View.VISIBLE);if(cam==null)startCamera();getSharedPreferences("vr",0).edit().putBoolean("passthrough",true).apply();camMsg="Camera World ON - nijer poribesh";}
   else if(id.equals("handmode")){twoHands=!twoHands;if(!twoHands){hand2X=-1;targetH2X=-1;}getSharedPreferences("vr",0).edit().putBoolean("twoHands",twoHands).apply();camMsg=twoHands?"Two hands":"One hand";}
   else if(id.startsWith("env")&&id.length()==4){env=Integer.parseInt(id.substring(3));passthrough=false;camSurface.setVisibility(View.INVISIBLE);getSharedPreferences("vr",0).edit().putInt("env",env).putBoolean("passthrough",false).apply();}
   else if(id.equals("youtube")||id.equals("netflix")||id.equals("spotify")){ensureTabs();String u=id.equals("youtube")?"https://m.youtube.com":id.equals("netflix")?"https://www.netflix.com":"https://open.spotify.com";if(tabs.size()<4)makeTab(u,id);else tabs.get(activeTab).loadUrl(u);panel=6;webBmpAt=0;}

   if(id.equals("moveleft")){wx=clamp(wx-90,-420,420);camMsg="Window left";}else if(id.equals("moveright")){wx=clamp(wx+90,-420,420);camMsg="Window right";}else if(id.equals("depthminus")){depth=clamp(depth-0.12f,0.45f,1.15f);camMsg="Depth "+Math.round(depth*100)+"% (kom = aro dure)";}else if(id.equals("depthplus")){depth=clamp(depth+0.12f,0.45f,1.15f);camMsg="Depth "+Math.round(depth*100)+"% (beshi = kache)";}else if(id.equals("sizeminus")){winScale=clamp(winScale-0.15f,0.45f,1.6f);full=false;camMsg="Window size "+Math.round(winScale*100)+"%";}
   else if(id.equals("sizeplus")){winScale=clamp(winScale+0.15f,0.45f,1.6f);camMsg="Window size "+Math.round(winScale*100)+"%";}
   else if(id.equals("fullbtn"))full=!full;
   else if(id.equals("realbtn")){passthrough=!passthrough;camSurface.setVisibility(passthrough?View.VISIBLE:View.INVISIBLE);if(passthrough&&cam==null)startCamera();}
   else if(id.equals("camside")){useFront=!useFront;handX=-1;baseArea=0;releaseCamera();startCamera();}
   else if(id.equals("camperm"))askCamera();
   else if(id.equals("headminus")){headSens=clamp(headSens-0.2f,0.4f,2.6f);getSharedPreferences("vr",0).edit().putFloat("headSens",headSens).apply();camMsg="Head sensitivity "+String.format(Locale.US,"%.1f",headSens);}
   else if(id.equals("headplus")){headSens=clamp(headSens+0.2f,0.4f,2.6f);getSharedPreferences("vr",0).edit().putFloat("headSens",headSens).apply();camMsg="Head sensitivity "+String.format(Locale.US,"%.1f",headSens);}
   else if(id.equals("headcal")){gyroInit=false;wx=0;wy=0;panTX=0;panTY=0;camPanX=0;camPanY=0;camMsg="Center set - tab samne";}
   else if(id.equals("browser")){panel=6;ensureTabs();}
   else if(id.startsWith("tab")&&id.length()==4){activeTab=Integer.parseInt(id.substring(3));webBmpAt=0;}
   else if(id.equals("newtab")){String[][]presets={{"https://www.google.com","Google"},{"https://m.youtube.com","YouTube"},{"https://en.wikipedia.org","Wikipedia"},{"https://www.bing.com","Bing"}};String[]pr=presets[tabs.size()%4];if(tabs.size()<4)makeTab(pr[0],pr[1]);}
   else if(id.equals("closetab")){if(tabs.size()>1){tabs.remove(activeTab);tabTitles.remove(activeTab);activeTab=Math.max(0,activeTab-1);webBmpAt=0;}}
   else if(id.equals("webback")){if(activeTab<tabs.size()&&tabs.get(activeTab).canGoBack())tabs.get(activeTab).goBack();webBmpAt=0;}
   else if(id.equals("webreload")){if(activeTab<tabs.size())tabs.get(activeTab).reload();webBmpAt=0;}
   else if(id.equals("scrollup")){if(activeTab<tabs.size())tabs.get(activeTab).scrollBy(0,-420);webBmpAt=0;}
   else if(id.equals("scrolldown")){if(activeTab<tabs.size())tabs.get(activeTab).scrollBy(0,420);webBmpAt=0;}
   else if(id.equals("webtap")){if(webRect!=null)webTap(clamp((dwellHX-webRect.left)/webRect.width(),0,1),clamp((dwellHY-webRect.top)/webRect.height(),0,1));}
   else if(id.equals("home")){panel=0;navSel=0;}else if(id.equals("calc"))panel=1;else if(id.equals("notes"))panel=2;
   else if(id.equals("search"))panel=3;else if(id.equals("game")){panel=4;score=0;lives=3;blocks.clear();}
   else if(id.equals("cinema")){panel=5;env=4;}
   else if(id.equals("env")){passthrough=false;camSurface.setVisibility(View.INVISIBLE);env=(env+1)%5;if(env==4)panel=5;camMsg="Environment";}
   else if(id.equals("depthcycle")){depth=depth<0.5f?0.55f:depth<0.68f?0.78f:depth<0.95f?1.0f:0.42f;camMsg="Tab depth "+Math.round(depth*100)+"% - kom = aro pichone";}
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
