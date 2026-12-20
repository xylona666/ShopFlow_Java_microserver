-- One database per service: no service reads another service's tables.
CREATE DATABASE inventory;
CREATE DATABASE orders;
CREATE DATABASE notifications;
