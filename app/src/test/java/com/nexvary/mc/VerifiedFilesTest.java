package com.nexvary.mc;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class VerifiedFilesTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    @Test public void expiresAtSevenDaysNotBefore() throws Exception {
        for(long delta:new long[]{-1,0,1}){
            File file=temp.newFile("MC-test"+delta+".jpg");
            long start=file.lastModified();
            VerifiedFiles.expire(temp.getRoot(),()->start+VerifiedFiles.TTL+delta);
            assertEquals(delta<0,file.exists());
        }
    }
    @Test public void independentJobsAndExternalSources() throws Exception {
        File dir=temp.newFolder("verified"), original=temp.newFile("original.jpg");
        File output=new File(dir,"MC-session.jpg"), other=new File(dir,"MC-other.pdf");
        assertTrue(output.createNewFile()); assertTrue(other.createNewFile());
        Files.createSymbolicLink(new File(dir,"MC-foreign.jpg").toPath(),original.toPath());
        File unrelated=new File(dir,"keep");assertTrue(unrelated.createNewFile());
        try(VerifiedFiles.Lease first=VerifiedFiles.acquire(output)){
            try(VerifiedFiles.Lease second=VerifiedFiles.acquire(output)){
                VerifiedFiles.clear(dir);
                assertTrue(output.exists()); assertFalse(other.exists());
            }
            VerifiedFiles.expire(dir,()->output.lastModified()+VerifiedFiles.TTL+1);
            assertTrue(output.exists());
        }
        VerifiedFiles.clear(dir);
        assertFalse(output.exists()); assertTrue(unrelated.exists()); assertTrue(original.exists());
    }
}
