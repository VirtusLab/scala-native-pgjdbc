-- Create a non-superuser for running tests.
-- The superuser "test" (from POSTGRES_USER) is used by openPrivilegedDB().
-- The regular user "testuser" is used by openDB() and must NOT be a superuser
-- so that tests like DatabaseMetaDataHideUnprivilegedObjectsTest work correctly.
CREATE USER testuser WITH PASSWORD 'testpass' NOSUPERUSER CREATEDB;
GRANT ALL PRIVILEGES ON DATABASE test TO testuser;
-- Allow testuser to create objects in the public schema
GRANT ALL ON SCHEMA public TO testuser;
-- HStoreTests (pgjdbc's docker/postgres-server creates it in db test)
CREATE EXTENSION IF NOT EXISTS hstore;
