-- Database-per-service: one database for each microservice.
-- Runs only the first time the PostgreSQL volume is created.
CREATE DATABASE hospital_db;
CREATE DATABASE map_db;
CREATE DATABASE maintenance_db;
