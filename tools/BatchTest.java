package com.nexvary.mc;


import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;



public class BatchTest {
    final File root;
    BatchTest(File dir){root=dir;}
    static void assertTrue(boolean b){if(!b) throw new AssertionError();}
    static void assertEquals(int a,int b){assertTrue(a==b);}
    File folder() throws Exception{return Files.createTempDirectory(root.toPath(),"batch").toFile();}
    public static void main(String[] args) throws Exception {
        BatchTest test=new BatchTest(new File(args[0]));
        test.hundredDistinctImagesSameNameAndTimestamp();
        test.progressiveRepeatedCommentsAndTail();
        if(System.getProperty("os.name").equals("Linux")){
            try(InputStream in=Files.newInputStream(Path.of("app/src/androidTest/assets/6.jpg"));
                OutputStream out=new FileOutputStream("/dev/full")){
                try{Jpeg.scan(in,out);throw new AssertionError("Storage failure suppressed");}
                catch(IOException expected){assertTrue(expected.getMessage().contains("No space left"));}
            }
            System.out.println("PASS real ENOSPC from Linux /dev/full");
        }
        System.out.println("PASS 100 JPEG copies and progressive marker regression");
    }

    public void hundredDistinctImagesSameNameAndTimestamp() throws Exception {
        Map<File,Integer> outputs=new HashMap<>();
        Set<Integer> colors=new HashSet<>();
        File dest=folder();
        for(int i=0;i<100;i++){
            File input=new File(folder(),"photo.jpg");
            BufferedImage image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
            for(int x=0;x<16;x++) for(int y=0;y<16;y++) image.setRGB(x,y,((25*(i%10))<<16)|((25*(i/10))<<8)|i);
            assertTrue(ImageIO.write(image,"jpeg",input));
            assertTrue(input.setLastModified(1000000000000L));
            byte[] original=Files.readAllBytes(input.toPath());
            int pixel=ImageIO.read(input).getRGB(8,8);
            colors.add(pixel);
            File output=Jpeg.reserve(dest);
            try(OutputStream out=new FileOutputStream(output)){Jpeg.scan(new ByteArrayInputStream(original),out);}
            assertTrue(Arrays.equals(original,Files.readAllBytes(input.toPath())));
            outputs.put(output,pixel);
        }
        assertEquals(100,outputs.size());
        assertEquals(100,colors.size());
        assertEquals(100,dest.list().length);
        for(Map.Entry<File,Integer> pair:outputs.entrySet()){
            assertEquals(pair.getValue().intValue(),ImageIO.read(pair.getKey()).getRGB(8,8));
            try(InputStream in=new FileInputStream(pair.getKey())){assertTrue(Jpeg.scan(in,null).isEmpty());}

        }
    }
    public void progressiveRepeatedCommentsAndTail() throws Exception {
        byte[] jpeg=Files.readAllBytes(Path.of("app/src/androidTest/assets/6.jpg"));
        byte[] extra=HexFormat.of().parseHex("fffe00044142ffed00044142fffe00044142");
        ByteArrayOutputStream src=new ByteArrayOutputStream();
        src.write(jpeg,0,jpeg.length-2);
        src.write(extra);
        src.write(255);src.write(217);
        ByteArrayOutputStream dst=new ByteArrayOutputStream();
        Set<String> fields=Jpeg.scan(new ByteArrayInputStream(src.toByteArray()),dst);
        assertTrue(fields.containsAll(List.of("COM","EXIF","ICC","IPTC/APP13")));
        assertTrue(Jpeg.scan(new ByteArrayInputStream(dst.toByteArray()),null).isEmpty());
        assertTrue(ImageIO.read(new ByteArrayInputStream(dst.toByteArray()))!=null);
        src.write(1);
        try{Jpeg.scan(new ByteArrayInputStream(src.toByteArray()),null);throw new AssertionError();}catch(IOException expected){}
    }
}
