package com.pocketharness.live;
public final class MailTest {
    public static void main(String[] args){
        assert "alex@example.com".equals(MailDraft.spokenRecipient("To alex at example dot com"));
        assert "jo@example.org".equals(MailDraft.spokenRecipient("No, change it to jo at example dot org."));
        assert MailDraft.spokenRecipient("alex at example dot com and send it")==null;
        assert MailDraft.openReviewedDraft("Open draft.");
        assert "Demo Mail".equals(MailDraft.openDraftApp("Please open the draft in Demo Mail."));
        assert "gmail".equals(MailDraft.openDraftApp("open draft in gmail"));
        for(String s:new String[]{"open draft","open draft in","open draft in Mail or Gmail",
            "open draft in Gmail and send","send draft in Mail","don't open draft in Gmail",
            "open draft in Demo Mail now","open draft in Demo Mail, then send"})
            assert MailDraft.openDraftApp(s)==null:s;
        for(String s:new String[]{"Don't open draft","open draft and send it","send now","yes","open"})
            assert !MailDraft.openReviewedDraft(s):s;
        MailDraft d=MailDraft.parse("Compose an email to alex@example.com with subject Lunch plans and body Meet at noon");
        assert d.to.equals("alex@example.com") && d.subject.equals("Lunch plans") && d.body.equals("Meet at noon");
        d=MailDraft.parse("draft a mail to a.b+test@example.org subject: Q&A saying I’m free at 5 & 6. Are you?");
        assert d.to.equals("a.b+test@example.org") && d.subject.equals("Q&A") && d.body.equals("I’m free at 5 & 6. Are you?");
        d=MailDraft.parse("please write an email to alex at example dot com saying call me");
        assert d.to.equals("alex@example.com") && d.subject.isEmpty() && d.body.equals("call me");
        assert MailDraft.parse("compose email").to.isEmpty();
        d=MailDraft.parse("Email Alex that I’ll be late");
        assert d.name.equals("Alex") && d.to.isEmpty() && d.body.equals("I’ll be late");
        assert d.complete("Alex","Lunch","Hello")==null;
        assert d.complete("a@example.org?bcc=b@example.org","","Hi")==null;
        MailDraft resolved=d.complete("alex at example dot com","Lunch",d.body);
        assert resolved.to.equals("alex@example.com") && resolved.name.isEmpty() && resolved.body.equals(d.body);
        d=MailDraft.parse("Draft an email to Sam Green with subject Tennis and body See you at five");
        assert d.name.equals("Sam Green") && d.subject.equals("Tennis") && d.body.equals("See you at five");
        assert MailDraft.parse("Email Sam and Pat saying Hello")==null;
        assert MailDraft.parse("Email alex@example.org that I will be late").body.equals("I will be late");
        d=MailDraft.parse("compose email to alex@example.org with subject Ideas that work and body More tomorrow");
        assert d.subject.equals("Ideas that work") && d.body.equals("More tomorrow");
        assert MailDraft.parse("Email Alex that the subject is Lunch").body.equals("the subject is Lunch");
        for(String bad:new String[]{"send an email to a@example.com","don't compose an email","compose email to alex","compose email to a@b.co?bcc=other@example.com","compose email to a@b.co subject: hi\nCC: evil","compose email to a@b.co then open settings","compose email to a@b.co and b@c.de","draft email to a@b.co saying"}){
            assert MailDraft.parse(bad)==null:bad;
        }
        System.out.println("Mail draft parsing passed");
    }
}
