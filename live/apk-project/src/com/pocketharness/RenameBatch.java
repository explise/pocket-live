package com.pocketharness.live;
import java.io.Serializable;
import java.util.*;

final class RenameBatch implements Serializable {
    static final class File implements Serializable {
        final String id,name;
        final long modified,size;
        final boolean writable;
        File(String id,String name,long modified,long size,boolean writable){
            this.id=id;this.name=name;this.modified=modified;this.size=size;this.writable=writable;
        }
    }
    static final class Step implements Serializable {
        final File source;
        final String target;
        volatile String state="Pending";
        Step(File f,String target){this.source=f;this.target=target;}
        void check(Collection<File> all){
            boolean found=false;
            for(File f:all){
                if(target.equalsIgnoreCase(f.name))throw new IllegalArgumentException("Name already taken · "+target);
                if(f.id.equals(source.id) && source.name.equals(f.name) && source.size==f.size &&
                        source.modified==f.modified && f.writable)found=true;
            }
            if(!found)throw new IllegalArgumentException("Check access or changes to "+source.name);
        }
    }
    final List<Step> steps=new ArrayList<>();
    RenameBatch(String prefix,List<File> picked,Collection<File> all,boolean byDate){
        if(!prefix.matches("[\\p{L}\\d][\\p{L}\\d _-]{0,39}"))throw new IllegalArgumentException("Enter a short prefix using letters or numbers.");
        if(picked.isEmpty() || picked.size()>10)throw new IllegalArgumentException("Select one to ten files.");
        List<File> order=new ArrayList<>(picked);
        if(byDate)order.sort(Comparator.comparingLong(f->f.modified));
        Set<String> ids=new HashSet<>();
        for(File f:order){
            if(!ids.add(f.id) || (byDate && f.modified<=0))throw new IllegalArgumentException("Check selection and dates.");
            int dot=f.name.lastIndexOf('.');
            String ext=dot>0?f.name.substring(dot):"";
            if(!ext.isEmpty() && !ext.matches("\\.[\\p{L}\\d_-]{1,32}"))throw new IllegalArgumentException("Unsupported extension.");
            Step step=new Step(f,prefix+String.format(Locale.US," %02d",steps.size()+1)+ext);
            step.check(all);
            steps.add(step);
        }
    }
    Step next(){
        for(Step s:steps)if(!s.state.equals("Changed"))return s.state.equals("Pending")?s:null;
        return null;
    }
    String report(){
        StringBuilder out=new StringBuilder();
        for(Step s:steps)out.append(s.source.name).append(" → ").append(s.target).append(" · ").append(s.state).append('\n');
        return out.toString();
    }
}
