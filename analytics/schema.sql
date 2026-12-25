CREATE TABLE IF NOT EXISTS daily_counts (day TEXT PRIMARY KEY, active INTEGER NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS daily_versions (
  day TEXT NOT NULL, version TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY(day,version)
) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS daily_tokens (
  day TEXT NOT NULL, token TEXT NOT NULL, version TEXT NOT NULL,
  PRIMARY KEY(day,token)
) WITHOUT ROWID;
CREATE TRIGGER IF NOT EXISTS daily_token_insert AFTER INSERT ON daily_tokens BEGIN
  INSERT INTO daily_counts(day,active) VALUES(NEW.day,1)
    ON CONFLICT(day) DO UPDATE SET active=active+1;
  INSERT INTO daily_versions(day,version,active) VALUES(NEW.day,NEW.version,1)
    ON CONFLICT(day,version) DO UPDATE SET active=active+1;
END;
CREATE TRIGGER IF NOT EXISTS daily_token_update AFTER UPDATE OF version ON daily_tokens
WHEN OLD.version<>NEW.version BEGIN
  UPDATE daily_versions SET active=active-1 WHERE day=OLD.day AND version=OLD.version;
  INSERT INTO daily_versions(day,version,active) VALUES(NEW.day,NEW.version,1)
    ON CONFLICT(day,version) DO UPDATE SET active=active+1;
END;