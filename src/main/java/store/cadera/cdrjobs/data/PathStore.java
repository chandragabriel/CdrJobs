package store.cadera.cdrjobs.data;

import java.sql.*;
import java.util.UUID;

/** Uses the core connection so profession resets and specialization removal commit together. */
public final class PathStore {
    public record Choice(String path, long changedAt, int remainder, int chain) {
        public long remaining(long now, long wait) {
            return path.isEmpty() ? 0 : Math.max(0,wait - (now - changedAt));
        }
    }
    public enum Result { SAVED, SAME, LOCKED, COOLDOWN, STALE }

    private final Connection db;
    private final Object lock;

    public PathStore(Connection db, Object lock) throws SQLException {
        this.db = db;
        this.lock = lock;
        try (var stmt = db.createStatement()) {
            stmt.executeUpdate("""
                CREATE TABLE IF NOT EXISTS job_specializations(
                    uuid TEXT NOT NULL, job TEXT NOT NULL, path TEXT NOT NULL,
                    changed_at INTEGER NOT NULL, remainder INTEGER NOT NULL DEFAULT 0,
                    chain INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(uuid,job))
                """);
        }
    }

    public Choice read(UUID id, String job) {
        synchronized (lock) {
            try (var s = db.prepareStatement("SELECT path,changed_at,remainder,chain FROM job_specializations WHERE uuid=? AND job=?")) {
                s.setString(1,id.toString()); s.setString(2,job);
                try (var r = s.executeQuery()) {
                    return r.next() ? new Choice(r.getString(1),r.getLong(2),r.getInt(3),r.getInt(4))
                            : new Choice("",0,0,0);
                }
            } catch (SQLException e) { throw new IllegalStateException("Cannot read specialization",e); }
        }
    }

    private int level(UUID id,String job) throws SQLException {
        try (var s=db.prepareStatement("SELECT level FROM job_progress WHERE uuid=? AND job=?")) {
            s.setString(1,id.toString()); s.setString(2,job);
            try(var r=s.executeQuery()){ return r.next()?r.getInt(1):1; }
        }
    }

    public Result choose(UUID id, String job, Choice expected, String path, int required, long now, long wait) {
        synchronized(lock) {
            Choice current = read(id,job);
            if (!current.path.equals(expected.path) || expected.changedAt!=current.changedAt) return Result.STALE;
            if (path.equals(current.path)) return Result.SAME;
            if (current.remaining(now,wait)>0) return Result.COOLDOWN;
            try (var s=db.prepareStatement("""
                INSERT OR REPLACE INTO job_specializations(uuid,job,path,changed_at)
                VALUES(?,?,?,?)
                """)) {
                if (level(id,job)<required) return Result.LOCKED;
                s.setString(1,id.toString()); s.setString(2,job); s.setString(3,path); s.setLong(4,now);
                s.executeUpdate();
                return Result.SAVED;
            } catch (SQLException e) { throw new IllegalStateException("Cannot save specialization",e); }
        }
    }

    public void clear(UUID id,String job) {
        synchronized(lock) {
            try(var s=db.prepareStatement("DELETE FROM job_specializations WHERE uuid=? AND job=?")) {
                s.setString(1,id.toString()); s.setString(2,job); s.executeUpdate();
            } catch(SQLException e) { throw new IllegalStateException("Cannot clear specialization",e); }
        }
    }

    public record Gain(long amount, boolean burst) {}

    public Gain reward(UUID id,String job,String path,long amount,int required,int rate,int interval) {
        Gain normal = new Gain(amount,false);
        if (amount<=0 || rate<=0) return normal;
        synchronized(lock) {
            Choice c=read(id,job);
            if(!path.equals(c.path) || c.path.isEmpty()) return normal;
            try (var s=db.prepareStatement("UPDATE job_specializations SET remainder=?,chain=? WHERE uuid=? AND job=?")) {
                if(level(id,job)<required) return normal;
                boolean burst=interval>0 && c.chain+1>=interval;
                int chain=burst || interval<=0 ? 0 : c.chain+1;
                int percent=Math.min(rate,100)*(burst?2:1);
                long fractional=(amount%100)*percent+c.remainder;
                long whole=amount/100;
                long bonus=whole > (Long.MAX_VALUE-fractional/100)/percent
                        ? Long.MAX_VALUE : whole*percent+fractional/100;
                s.setInt(1,(int)(fractional%100)); s.setInt(2,chain);
                s.setString(3,id.toString()); s.setString(4,job); s.executeUpdate();
                return new Gain(amount+Math.min(Long.MAX_VALUE-amount,bonus),burst);
            } catch(SQLException e) { throw new IllegalStateException("Cannot save specialization progress",e); }
        }
    }
}
