package store.cadera.cdrjobs.data;

import org.junit.*;
import static org.junit.Assert.*;
import java.util.UUID;
import java.sql.*;
import java.nio.file.Files;

public class PathStoreTest {
    private final UUID id=UUID.randomUUID();
    private Connection db;
    private PathStore paths;
    private java.nio.file.Path file;
    private void connect() throws Exception {
        db=DriverManager.getConnection("jdbc:sqlite:"+file);
        paths=new PathStore(db,this);
    }
    @Before public void setup() throws Exception {
        file=Files.createTempFile("paths",".db");
        connect();
        try (var s=db.createStatement()) {
            s.execute("CREATE TABLE job_progress(uuid TEXT,job TEXT,level INTEGER)");
            s.execute("INSERT INTO job_progress VALUES('"+id+"','MINER',25),('"+id+"','FISHER',30)");
        }
    }
    @After public void cleanup() throws Exception { db.close(); Files.deleteIfExists(file); }

    private void pick() {
        assertEquals(PathStore.Result.SAVED,paths.choose(id,"MINER",paths.read(id,"MINER"),"ABYSS",25,1000,60000));
    }
    @Test public void cooldownAndStaleConfirmation() {
        var old=paths.read(id,"MINER");
        assertEquals(PathStore.Result.LOCKED,paths.choose(id,"MINER",old,"ABYSS",26,1000,60000));
        pick();
        assertEquals(PathStore.Result.STALE,paths.choose(id,"MINER",old,"HIGHLAND",25,70000,60000));
        var current=paths.read(id,"MINER");
        assertEquals(PathStore.Result.SAME,paths.choose(id,"MINER",current,"ABYSS",25,3000,60000));
        assertEquals(PathStore.Result.COOLDOWN,paths.choose(id,"MINER",current,"HIGHLAND",25,60999,60000));
        assertEquals(PathStore.Result.SAVED,paths.choose(id,"MINER",current,"HIGHLAND",25,61000,60000));
        assertEquals("HIGHLAND",paths.read(id,"MINER").path());
    }
    @Test public void carryAndBurstSurviveRestart() throws Exception {
        pick();
        long xp=0;
        for (int i=0;i<9;i++) xp+=paths.reward(id,"MINER","ABYSS",3,25,15,10).amount();
        assertEquals(31,xp);
        db.close(); connect();
        assertEquals(9,paths.read(id,"MINER").chain());
        assertEquals(5,paths.read(id,"MINER").remainder());
        var gain=paths.reward(id,"MINER","ABYSS",10,25,15,10);
        assertTrue(gain.burst());
        assertEquals(13,gain.amount());
        assertEquals(0,paths.read(id,"MINER").chain());
    }
    @Test public void isolationAndReset() {
        pick();
        assertEquals(100,paths.reward(id,"MINER","HIGHLAND",100,25,12,10).amount());
        assertEquals(100,paths.reward(id,"MINER","ABYSS",100,26,15,10).amount());
        assertEquals(100,paths.reward(UUID.randomUUID(),"MINER","ABYSS",100,25,15,10).amount());
        assertEquals(0,paths.read(id,"MINER").chain());
        assertEquals(PathStore.Result.SAVED,paths.choose(id,"FISHER",paths.read(id,"FISHER"),"RIVER",25,1001,60000));
        paths.clear(id,"MINER");
        assertEquals("",paths.read(id,"MINER").path());
        assertEquals("RIVER",paths.read(id,"FISHER").path());
    }
    @Test public void noBurstAndOverflowProtection() {
        pick();
        assertEquals(115,paths.reward(id,"MINER","ABYSS",100,25,15,0).amount());
        assertEquals(Long.MAX_VALUE,paths.reward(id,"MINER","ABYSS",Long.MAX_VALUE,25,100,1).amount());
        assertEquals(0,paths.reward(id,"MINER","ABYSS",0,25,100,1).amount());
    }
}