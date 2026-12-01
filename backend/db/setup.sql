-- One-time PostgreSQL setup for ResQNet. Run as the postgres superuser (psql asks for its password):
--   & "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -f backend\db\setup.sql
-- The backend creates the tables itself on first start (spring.jpa.hibernate.ddl-auto=update)
-- and loads the demo data into the empty database.

CREATE USER resqnet WITH PASSWORD 'resqnet';
CREATE DATABASE resqnet OWNER resqnet ENCODING 'UTF8';
