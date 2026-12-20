package com.pocketharness.live;

public final class NoteRequestTest {
    public static void main(String[] args){
        NoteRequest folder=NoteRequest.parse("Create a new folder in Markor named Trip plans.");
        assert folder.folder && folder.name.equals("Trip plans");
        NoteRequest note=NoteRequest.parse("Create a new note in Markor named Weekend.md with the following text: Buy train tickets on Friday");
        assert !note.folder && note.name.equals("Weekend") && note.extension.equals(".md") && note.body.equals("Buy train tickets on Friday");
        assert NoteRequest.parse("Please make a Markor note called packing saying socks and shoes").body.equals("socks and shoes");
        assert NoteRequest.parse("Add a note in Markor titled Plans.txt containing Keep CAPITALS!").extension.equals(".txt");
        for(String s:new String[]{"don't make a Markor folder called X","create a new folder in Markor named ../outside","create a Markor folder named X then open mail","create a Markor note named work","add a note in Markor called run.sh saying hello","create a folder in Markor named a/b","create a note in Markor named secret saying ","create a Markor note named .hidden saying something","create a note in Markor called a.md.txt saying test","delete notes in Markor","create a note called shopping saying buy milk"})
            assert NoteRequest.parse(s)==null:s;
        System.out.println("Markor names, body fidelity and refusal boundaries passed");
    }
}
