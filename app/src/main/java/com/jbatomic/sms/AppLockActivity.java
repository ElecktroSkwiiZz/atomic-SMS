package com.jbatomic.sms;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.biometrics.BiometricManager;
public final class AppLockActivity extends Activity {
    private CancellationSignal signal;private boolean prompting;
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);LinearLayout frame=Ui.frame(this);LinearLayout screen=Ui.column(this);screen.setGravity(Gravity.CENTER);screen.setPadding(Ui.dp(this,24),Ui.dp(this,24),Ui.dp(this,24),Ui.dp(this,24));frame.addView(screen,new LinearLayout.LayoutParams(-1,-1));Ui.title(this,screen,"ATOMIC SMS");Ui.caption(this,screen,Ui.t("Authentification requise","Authentication required"));Ui.button(this,screen,Ui.t("Déverrouiller","Unlock"),this::authenticate);Ui.button(this,screen,Ui.t("Fermer","Close"),()->{setResult(RESULT_CANCELED);finish();});if(b==null)screen.post(this::authenticate);}
    private void authenticate(){if(prompting||isFinishing())return;KeyguardManager km=getSystemService(KeyguardManager.class);if(km==null||!km.isDeviceSecure()){Ui.toast(this,Ui.t("Configurez un verrouillage Android pour accéder à l’application","Set up Android screen lock to access the app"));return;}prompting=true;try{
        if(Build.VERSION.SDK_INT>=30){signal=new CancellationSignal();new BiometricPrompt.Builder(this).setTitle(Ui.t("Déverrouiller ATOMIC SMS","Unlock ATOMIC SMS")).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG|BiometricManager.Authenticators.DEVICE_CREDENTIAL).build().authenticate(signal,getMainExecutor(),new BiometricPrompt.AuthenticationCallback(){@Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){prompting=false;setResult(RESULT_OK);finish();}@Override public void onAuthenticationError(int code,CharSequence message){prompting=false;if(!isFinishing())Ui.toast(AppLockActivity.this,message.toString());}});}
        else{Intent i=km.createConfirmDeviceCredentialIntent("ATOMIC SMS",Ui.t("Confirmez votre code","Confirm device credential"));if(i==null)throw new IllegalStateException();startActivityForResult(i,1);}
    }catch(RuntimeException e){prompting=false;Ui.toast(this,Ui.t("Authentification indisponible","Authentication unavailable"));}}
    @Override protected void onActivityResult(int request,int result,Intent i){super.onActivityResult(request,result,i);if(request==1){prompting=false;if(result==RESULT_OK){setResult(RESULT_OK);finish();}}}
    @Override protected void onDestroy(){if(signal!=null)signal.cancel();super.onDestroy();}
}