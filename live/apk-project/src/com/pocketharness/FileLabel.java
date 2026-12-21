package com.pocketharness.live;
final class FileLabel {
    final String name,mime;
    final long size;
    FileLabel(String name,String mime,long size){
        if(name==null || name.trim().isEmpty() || name.length()>200 || name.matches("(?s).*[/\\\\\\p{C}].*")
            || size<0 || mime==null || !mime.matches("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+"))
            throw new IllegalArgumentException();
        this.name=name;this.size=size;this.mime=mime;
    }
    boolean same(FileLabel other){
        return other!=null && size==other.size && name.equals(other.name) && mime.equals(other.mime);
    }
}
