package com.pocketharness.live;
import java.util.*;
public class PickedPhotosTest {
    public static void main(String[] args){
        List<String> all=Arrays.asList("a","b","c");
        List<String> list=PickedPhotos.select("Share just the first and third pictures I picked.",all);
        assert PickedPhotos.remaining(list).equals(Arrays.asList("a","c"));
        assert ListEdit.apply(list,"remove photo two",true)<0;
        assert ListEdit.apply(list,"remove the third photo",true)==3;
        assert PickedPhotos.remaining(list).equals(Collections.singletonList("a"));
        assert PickedPhotos.select("Share the fifth photo",all)==null;
        assert PickedPhotos.select("Share photos",Arrays.asList("a","a"))==null;
        assert PickedPhotos.select("Share photos",Collections.singletonList("a"))==null;
        assert PickedPhotos.remaining(PickedPhotos.select("Share photos",all)).equals(all);
    }
}
