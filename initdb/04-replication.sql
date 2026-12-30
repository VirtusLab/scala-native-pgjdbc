-- LogicalReplicationStatusTests writes WAL in a second database (pgjdbc's post-startup.sh creates it too)
CREATE DATABASE test_2 OWNER test;
