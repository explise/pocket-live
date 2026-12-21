package com.pocketharness.live;
import android.content.*;
import android.os.*;
import android.provider.CalendarContract;
import android.widget.*;
import java.util.*;

public final class InvitationActivity extends ReviewPage {
    private final CalendarDraft.Gate gate=new CalendarDraft.Gate();
    private EditText title,date,start,end,place;
    protected void onCreate(Bundle saved){
        super.onCreate(saved);
        CalendarDraft draft=CalendarDraft.fromMessage(request);
        if(draft==null){finish();return;}
        CalendarDraft.Resolved parsed=draft.resolve(TimeZone.getDefault());
        header("Review invitation",parsed.ok()?parsed.summary(TimeZone.getDefault())+"\n"+parsed.timezone:parsed.problem);
        title=field("Title",draft.title);
        date=field("Local date · yyyy-MM-dd",draft.date);
        start=field("Start · HH:mm",draft.start);
        end=field("End · HH:mm",draft.end);
        place=field("Location",draft.location);
        action("Open calendar editor",this::open);
        cancelButton();
    }
    private String value(EditText field){return field.getText().toString();}
    private void open(){
        CalendarDraft d=CalendarDraft.of(value(title),value(date),value(start),value(end),value(place));
        TimeZone zone=TimeZone.getDefault();
        CalendarDraft.Insert data=gate.take(d,zone);
        if(data==null){status.setText(d.resolve(zone).problem);return;}
        Intent i=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,data.beginMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,data.endMillis)
            .putExtra(CalendarContract.Events.TITLE,data.title)
            .putExtra(CalendarContract.Events.EVENT_LOCATION,data.location)
            .putExtra(CalendarContract.Events.EVENT_TIMEZONE,data.timezone);
        try{startActivity(i);finish();}
        catch(RuntimeException blocked){gate.failed();status.setText("No calendar editor available. Nothing saved.");}
    }
}
