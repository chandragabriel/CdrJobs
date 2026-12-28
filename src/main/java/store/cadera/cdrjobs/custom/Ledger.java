package store.cadera.cdrjobs.custom;

import java.sql.*;
import java.time.*;
import java.util.UUID;

/** Main-thread only. Commit the claim before delivering external rewards. */
final class Ledger implements AutoCloseable {
    private final Connection db;
    private static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");

    Ledger(String url) throws SQLException {
        db = DriverManager.getConnection(url);
        try (Statement s = db.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=NORMAL");
            s.execute("CREATE TABLE IF NOT EXISTS progress(player TEXT,job TEXT,level INTEGER,xp INTEGER,day TEXT,actions INTEGER,paid INTEGER,PRIMARY KEY(player,job))");
            s.execute("CREATE TABLE IF NOT EXISTS cooldown(player TEXT,job TEXT,activity TEXT,until_ms INTEGER,PRIMARY KEY(player,job,activity))");
            s.execute("CREATE TABLE IF NOT EXISTS recent_build(pos TEXT PRIMARY KEY,expires INTEGER NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS build_expiry ON recent_build(expires)");
            s.execute("CREATE TABLE IF NOT EXISTS placed(pos TEXT PRIMARY KEY)");
        } catch (SQLException e) { db.close(); throw e; }
    }

    record State(int level, long xp, int actions, long paid) {}
    record Claim(State before, State after, long money) {}

    State read(UUID player, UUID job, long now) throws SQLException {
        try (var q = db.prepareStatement("SELECT level,xp,day,actions,paid FROM progress WHERE player=? AND job=?")) {
            q.setString(1, player.toString());
            q.setString(2, job.toString());
            try (var r = q.executeQuery()) {
                if (!r.next()) return new State(1,0,0,0);
                boolean today = day(now).equals(r.getString(3));
                return new State(r.getInt(1),r.getLong(2),today ? r.getInt(4) : 0,today ? r.getLong(5) : 0);
            }
        }
    }

    private static String day(long now) {
        return Instant.ofEpochMilli(now).atZone(ZONE).toLocalDate().toString();
    }

    Claim claim(UUID player, UUID job, String activity, long now, int seconds, int gain,
                int cost, int limit, int daily, long cashLimit, int rewardLevel,
                long cash, boolean won) throws SQLException {
        State old = read(player, job, now);
        if (old.actions >= daily) return null;
        String id = player.toString(), key = job.toString();
        try (var s = db.prepareStatement("SELECT until_ms FROM cooldown WHERE player=? AND job=? AND activity=?")) {
            s.setString(1,id); s.setString(2,key); s.setString(3,activity);
            try (var r = s.executeQuery()) { if (r.next() && now < r.getLong(1)) return null; }
        }
        long total = old.xp + gain;
        int level = Math.max(old.level, (int)Math.min(limit, old.level + total / cost));
        boolean eligible = won && (rewardLevel == 0 || (old.level < rewardLevel && level >= rewardLevel));
        long payout = eligible ? Math.min(cash, Math.max(0L,cashLimit - old.paid)) : 0;
        State next = new State(level, level >= limit ? 0 : total % cost, old.actions + 1, old.paid + payout);
        db.setAutoCommit(false);
        try (var write = db.prepareStatement("INSERT OR REPLACE INTO progress VALUES(?,?,?,?,?,?,?)");
             var timer = db.prepareStatement("INSERT OR REPLACE INTO cooldown VALUES(?,?,?,?)")) {
            write.setString(1,id); write.setString(2,key); write.setInt(3,next.level); write.setLong(4,next.xp);
            write.setString(5,day(now)); write.setInt(6,next.actions); write.setLong(7,next.paid);
            write.executeUpdate();
            timer.setString(1,id); timer.setString(2,key); timer.setString(3,activity);
            timer.setLong(4,now + seconds * 1000L);
            timer.executeUpdate();
            db.commit();
            return new Claim(old,next,payout);
        } catch (SQLException failure) {
            db.rollback();
            throw failure;
        } finally { db.setAutoCommit(true); }
    }

    boolean allowPlacement(String pos, long now) throws SQLException {
        try (var q = db.prepareStatement("INSERT INTO recent_build(pos,expires) VALUES(?,?) "
                + "ON CONFLICT(pos) DO UPDATE SET expires=excluded.expires WHERE recent_build.expires<=?")) {
            q.setString(1,pos); q.setLong(2,now + 3600000L); q.setLong(3,now);
            return q.executeUpdate() == 1;
        }
    }

    void prune(long now) throws SQLException {
        try (var s = db.prepareStatement("DELETE FROM recent_build WHERE pos IN (SELECT pos FROM recent_build WHERE expires<=? LIMIT 1000)")) {
            s.setLong(1,now); s.executeUpdate();
        }
    }

    boolean mark(String pos) throws SQLException {
        try (var s = db.prepareStatement("INSERT OR IGNORE INTO placed VALUES(?)")) {
            s.setString(1,pos);
            return s.executeUpdate() == 1;
        }
    }

    boolean remove(String pos) throws SQLException {
        try (var s = db.prepareStatement("DELETE FROM placed WHERE pos=?")) {
            s.setString(1,pos);
            return s.executeUpdate() == 1;
        }
    }

    @Override public void close() throws SQLException { db.close(); }
}
