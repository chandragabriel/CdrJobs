package store.cadera.cdrjobs.custom;

import java.nio.file.Files;
import java.time.Instant;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerTest {
    private final UUID player=UUID.randomUUID(), job=UUID.randomUUID();
    private final long now=Instant.parse("2026-01-02T16:59:50Z").toEpochMilli();

    @Test public void persistsCooldownAndResetsLimitsAtJakartaMidnight() throws Exception {
        var file=Files.createTempFile("jobs-test",".db");
        String url="jdbc:sqlite:"+file;
        try {
            try(var db=new Ledger(url)) {
                var c=db.claim(player,job,"CRAFT",now,5,20,100,10,2,15,0,10,true);
                assertEquals(10,c.money());
                assertTrue(db.mark("a"));
            }
            try(var db=new Ledger(url)) {
                assertFalse(db.mark("a"));
                assertTrue(db.remove("a"));
                assertFalse(db.remove("a"));
                assertNull(db.claim(player,job,"CRAFT",now+1000,5,20,100,10,2,15,0,10,true));
                var c=db.claim(player,job,"SMELT",now+1000,5,20,100,10,2,15,0,10,true);
                assertEquals(5,c.money());
                assertEquals(40,c.after().xp());
                assertNull(db.claim(player,job,"CRAFT",now+6000,5,20,100,10,2,15,0,10,true));
                var tomorrow=db.claim(player,job,"CRAFT",now+10000,5,20,100,10,2,15,0,10,true);
                assertEquals(10,tomorrow.money());
                assertEquals(60,tomorrow.after().xp());
                assertEquals(1,tomorrow.after().actions());
            }
        } finally { Files.deleteIfExists(file); }
    }
    @Test public void placingAgainAfterBreakingCannotLoopRewards() throws Exception {
        try(var db=new Ledger("jdbc:sqlite::memory:")) {
            assertTrue(db.mark("world:1"));
            assertTrue(db.allowPlacement("world:1",now));
            assertTrue(db.remove("world:1"));
            assertTrue(db.mark("world:1"));
            assertFalse(db.allowPlacement("world:1",now+60000));
            assertTrue(db.allowPlacement("world:2",now+60000));
            db.prune(now+3600000);
            assertTrue(db.allowPlacement("world:1",now+3600000));
            assertFalse(db.allowPlacement("world:2",now+3600000));
        }
    }
    @Test public void paysOnceOnCrossingAndSeparatesProfiles() throws Exception {
        try(var db=new Ledger("jdbc:sqlite::memory:")) {
            var c=db.claim(player,job,"KILL",now,1,325,100,5,9,100,3,10,true);
            assertEquals(4,c.after().level());
            assertEquals(25,c.after().xp());
            assertEquals(10,c.money());
            c=db.claim(player,job,"KILL",now+1000,1,200,100,5,9,100,3,10,true);
            assertEquals(0,c.money());
            assertEquals(5,c.after().level());
            assertEquals(0,c.after().xp());
            assertEquals(1,db.read(UUID.randomUUID(),job,now).level());
            assertEquals(1,db.read(player,UUID.randomUUID(),now).level());
            assertEquals(0,db.claim(player,job,"KILL",now+2000,1,50,100,5,9,100,0,80,false).money());
        }
    }
}