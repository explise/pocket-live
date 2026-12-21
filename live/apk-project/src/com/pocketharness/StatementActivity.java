package com.pocketharness.live;
import android.content.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import java.util.*;

public final class StatementActivity extends ReviewPage {
    private StatementAmounts.Kind field;
    private volatile int generation;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        field=StatementAmounts.request(request);
        if(field==null){finish();return;}
        header(field.label,"Choose one PDF. Only the first 10 pages are searched, on this device.");
        if(Build.VERSION.SDK_INT<35)status.setText("Reading PDF text needs Android 15 or later.");
        else action("Choose PDF",()->pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf"),1));
        cancelButton();
    }
    protected void onStop(){generation++;super.onStop();}
    protected void onActivityResult(int code,int result,Intent i){
        super.onActivityResult(code,result,i);
        if(code!=1 || result!=RESULT_OK || i==null || i.getData()==null || Build.VERSION.SDK_INT<35)return;
        Uri uri=i.getData();int turn=++generation;
        status.setText("Reading up to 10 pages…");
        new Thread(()->{
            String resultText=read(uri,turn);
            runOnUiThread(()->{if(active() && generation==turn)status.setText(resultText);});
        }).start();
    }
    private boolean granted(Uri uri){
        return "content".equals(uri.getScheme()) && checkUriPermission(uri,android.os.Process.myPid(),
            android.os.Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)==0;
    }
    private String read(Uri uri,int turn){
        String denied="Can’t access this PDF. Choose it again.";
        if(!granted(uri))return denied;
        try(ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r")){
            if(fd==null || fd.getStatSize()<0)return "Choose a local PDF with a known size.";
            if(fd.getStatSize()>25L*1024*1024)return "Choose a PDF up to 25 MB.";
            try(PdfRenderer pdf=new PdfRenderer(fd)){
                List<String> pages=new ArrayList<>();
                int total=pdf.getPageCount(),blank=0;
                for(int n=0;n<Math.min(total,StatementAmounts.MAX_PAGES);n++){
                    if(turn!=generation || !granted(uri))return denied;
                    try(PdfRenderer.Page page=pdf.openPage(n)){
                        StringBuilder text=new StringBuilder();
                        for(android.graphics.pdf.content.PdfPageTextContent part:page.getTextContents()){
                            text.append(part.getText()).append('\n');
                            if(text.length()>200000)return "Too much text on page "+(n+1)+".";
                        }
                        if(text.toString().trim().isEmpty())blank++;
                        pages.add(text.toString());
                    }
                }
                if(!granted(uri))return denied;
                StatementAmounts.Scan scan=StatementAmounts.scan(pages);
                StringBuilder result=new StringBuilder("Checked "+scan.pages+" of "+total+" pages · 10-page limit");
                if(blank>0)result.append("\nPages without readable text (possibly scans) · ").append(blank);
                int count=0;
                for(List<StatementAmounts.Hit> list:Arrays.asList(scan.found,scan.conflicts))
                    for(StatementAmounts.Hit hit:list)if(hit.kind==field){
                        if(count++==0 && list==scan.conflicts)result.append("\nConflicting amounts");
                        if(count>20)return "Too many matching amounts. Check the statement directly.";
                        result.append("\n").append(hit.amount).append(" · Page ").append(hit.pages.toString().replaceAll("[\\[\\]]",""));
                    }
                if(count==0)result.append("\nNo clear labeled amount in the readable text.");
                return result.toString();
            }
        }catch(SecurityException blocked){return granted(uri)?"Password-protected or restricted PDF.":denied;}
        catch(Exception error){return "Can’t read that PDF. Choose a local, unlocked text PDF.";}
    }
}
