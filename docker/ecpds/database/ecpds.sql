-- Initialize a fresh database; do not run this file against an existing installation.
-- Create users for the Master (master)
CREATE USER IF NOT EXISTS master@'%';
GRANT ALL PRIVILEGES ON ecpds.* TO 'master'@'%';
FLUSH PRIVILEGES;

SET FOREIGN_KEY_CHECKS = 0;

/*M!999999\- enable the sandbox mode */ 
-- MariaDB dump 10.19-11.4.8-MariaDB, for debian-linux-gnu (x86_64)
--
-- Host: localhost    Database: ecpds
-- ------------------------------------------------------
-- Server version	11.4.8-MariaDB-ubu2404

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!40101 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*M!100616 SET @OLD_NOTE_VERBOSITY=@@NOTE_VERBOSITY, NOTE_VERBOSITY=0 */;

--
-- Current Database: `ecpds`
--

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `ecpds` /*!40100 DEFAULT CHARACTER SET latin1 COLLATE latin1_swedish_ci */;

USE `ecpds`;

--
-- Table structure for table `ACTIVITY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `ACTIVITY` (
  `ACT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ACT_PLUGIN` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `ACT_HOST` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `ACT_AGENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`ACT_ID`),
  KEY `ECU_NAME` (`ECU_NAME`),
  CONSTRAINT `ACTIVITY_ibfk_1` FOREIGN KEY (`ECU_NAME`) REFERENCES `ECUSER` (`ECU_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `ALIAS`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `ALIAS` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ALI_DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  PRIMARY KEY (`DES_NAME`,`ALI_DES_NAME`),
  KEY `ALI_DES_NAME` (`ALI_DES_NAME`),
  CONSTRAINT `ALIAS_ibfk_1` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`),
  CONSTRAINT `ALIAS_ibfk_2` FOREIGN KEY (`ALI_DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `ASSOCIATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `ASSOCIATION` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_NAME` decimal(10,0) NOT NULL DEFAULT 0,
  `ASO_PRIORITY` decimal(10,0) NOT NULL DEFAULT 0,
  PRIMARY KEY (`DES_NAME`,`HOS_NAME`),
  KEY `HOS_NAME` (`HOS_NAME`),
  CONSTRAINT `ASSOCIATION_ibfk_1` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`),
  CONSTRAINT `ASSOCIATION_ibfk_2` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ASSOCIATION`
--

LOCK TABLES `ASSOCIATION` WRITE;
/*!40000 ALTER TABLE `ASSOCIATION` DISABLE KEYS */;
INSERT INTO `ASSOCIATION` VALUES
('ecmwf_indexed_to_fdb',101,0),
('ecmwf_indexed_to_fdb',103,0),
('ecmwf_whole_to_fdb',102,0),
('ecmwf_whole_to_fdb',103,0),
('efas_iconeu_opendata',9,0),
('efas_iconeu_opendata',16,0),
('fdb_to_portal',104,0),
('hourly_aq',9,0),
('hourly_aq',10,0),
('s2s_kwbc_enfo',9,0),
('s2s_kwbc_enfo',17,0),
('wis2_sbo',9,0),
('wis2_sbo',14,0),
('wis2_sbo',15,0);
/*!40000 ALTER TABLE `ASSOCIATION` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `PORTAL_TRAFFIC`
--

CREATE TABLE `PORTAL_TRAFFIC` (
  `PTR_USER`         varchar(64)   CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `PTR_TIME`         datetime      NOT NULL,
  `PTR_CONNECTIONS`  int           NOT NULL DEFAULT 0,
  `PTR_DENIALS`      bigint        NOT NULL DEFAULT 0,
  `PTR_BYTES_IN`     bigint        NOT NULL DEFAULT 0,
  `PTR_BYTES_OUT`    bigint        NOT NULL DEFAULT 0,
  `PTR_DURATION_IN`  bigint        NOT NULL DEFAULT 0,
  `PTR_DURATION_OUT` bigint        NOT NULL DEFAULT 0,
  PRIMARY KEY (`PTR_USER`, `PTR_TIME`),
  KEY `portalTrafficTime` (`PTR_TIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `PORTAL_TRAFFIC_DAILY`
--

CREATE TABLE `PORTAL_TRAFFIC_DAILY` (
  `PTD_USER`         varchar(64)   CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `PTD_DATE`         date          NOT NULL,
  `PTD_CONNECTIONS`  int           NOT NULL DEFAULT 0,
  `PTD_DENIALS`      bigint        NOT NULL DEFAULT 0,
  `PTD_BYTES_IN`     bigint        NOT NULL DEFAULT 0,
  `PTD_BYTES_OUT`    bigint        NOT NULL DEFAULT 0,
  `PTD_DURATION_IN`  bigint        NOT NULL DEFAULT 0,
  `PTD_DURATION_OUT` bigint        NOT NULL DEFAULT 0,
  PRIMARY KEY (`PTD_USER`, `PTD_DATE`),
  KEY `portalTrafficDailyDate` (`PTD_DATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `AI_API_TRAFFIC`
--

CREATE TABLE `AI_API_TRAFFIC` (
  `AAT_USER`     varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `AAT_TIME`     datetime    NOT NULL,
  `AAT_CALLS`    bigint      NOT NULL DEFAULT 0,
  `AAT_ERRORS`   bigint      NOT NULL DEFAULT 0,
  `AAT_LIMITED`  bigint      NOT NULL DEFAULT 0,
  `AAT_DURATION` bigint      NOT NULL DEFAULT 0,
  PRIMARY KEY (`AAT_USER`, `AAT_TIME`),
  KEY `aiApiTrafficTime` (`AAT_TIME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `AI_API_TRAFFIC_DAILY`
--

CREATE TABLE `AI_API_TRAFFIC_DAILY` (
  `AAD_USER`     varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `AAD_DATE`     date        NOT NULL,
  `AAD_CALLS`    bigint      NOT NULL DEFAULT 0,
  `AAD_ERRORS`   bigint      NOT NULL DEFAULT 0,
  `AAD_LIMITED`  bigint      NOT NULL DEFAULT 0,
  `AAD_DURATION` bigint      NOT NULL DEFAULT 0,
  PRIMARY KEY (`AAD_USER`, `AAD_DATE`),
  KEY `aiApiTrafficDailyDate` (`AAD_DATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `PORTAL_BYTES_SNAPSHOT`
--

CREATE TABLE `PORTAL_BYTES_SNAPSHOT` (
  `PBS_USER`           varchar(64)  CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `PBS_MINUTE`         datetime     NOT NULL,
  `PBS_UPLOAD_BYTES`   bigint       NOT NULL DEFAULT 0,
  `PBS_DOWNLOAD_BYTES` bigint       NOT NULL DEFAULT 0,
  PRIMARY KEY (`PBS_USER`, `PBS_MINUTE`),
  KEY `portalBytesSnapshotMinute` (`PBS_MINUTE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `DESTINATION_BYTES_SNAPSHOT`
--

CREATE TABLE `DESTINATION_BYTES_SNAPSHOT` (
  `DBS_DESTINATION`    varchar(64)  CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `DBS_MINUTE`         datetime     NOT NULL,
  `DBS_UPLOAD_BYTES`   bigint       NOT NULL DEFAULT 0,
  `DBS_DOWNLOAD_BYTES` bigint       NOT NULL DEFAULT 0,
  PRIMARY KEY (`DBS_DESTINATION`, `DBS_MINUTE`),
  KEY `destinationBytesSnapshotMinute` (`DBS_MINUTE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `MOVER_AVAILABILITY_SNAPSHOT`
--

CREATE TABLE `MOVER_AVAILABILITY_SNAPSHOT` (
  `MAS_MOVER`      varchar(32)  CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `MAS_MINUTE`     datetime     NOT NULL,
  `MAS_AVAILABLE`  smallint(6)  NOT NULL DEFAULT 0,
  PRIMARY KEY (`MAS_MOVER`, `MAS_MINUTE`),
  KEY `moverAvailabilitySnapshotMinute` (`MAS_MINUTE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;

--
-- Table structure for table `BANDWIDTH`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `BANDWIDTH` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `BAN_DATE` varchar(10) CHARACTER SET utf8mb3 COLLATE utf8mb3_general_ci DEFAULT NULL,
  `BAN_BYTES` decimal(41,0) DEFAULT NULL,
  `BAN_DURATION` decimal(41,0) DEFAULT NULL,
  `BAN_FILES` bigint(21) NOT NULL DEFAULT 0,
  KEY `bandwidthSearch` (`DES_NAME`,`BAN_DATE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `CATEGORY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `CATEGORY` (
  `CAT_ID` bigint(20) NOT NULL DEFAULT 0,
  `CAT_NAME` varchar(255) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `CAT_DESCRIPTION` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `CAT_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`CAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `CATEGORY`
--

LOCK TABLES `CATEGORY` WRITE;
/*!40000 ALTER TABLE `CATEGORY` DISABLE KEYS */;
INSERT INTO `CATEGORY` VALUES
(103,'operator','Operator Users',1),
(104,'administrator','Administrator Users',1),
(105,'mstate','Member State Users',1),
(1001,'monitoring','Global Monitoring Information',1),
(1002,'admin','Administration Tasks',1),
(1003,'datafile','Data File Information',1),
(1004,'transfer info','Data Transfer Information',1),
(1005,'transfer admin','Data Transfer Administration',1),
(10005,'transfers','View own Transfers, but not listings',1),
(10052,'operations','Access all Destinations',1),
(10055,'hourly_aq operations','Destination Operations & Monitoring',1),
(10059,'wis2_sbo operations','Destination Operations & Monitoring',1),
(10060,'efas_iconeu_opendata operations','Destination Operations & Monitoring',1),
(10061,'s2s_kwbc_enfo operations','Destination Operations & Monitoring',1),
(10062,'ecmwf_indexed_to_fdb operations','Destination Operations & Monitoring',1),
(10063,'ecmwf_whole_to_fdb operations','Destination Operations & Monitoring',1),
(10064,'fdb_to_portal operations','Destination Operations & Monitoring',1);
/*!40000 ALTER TABLE `CATEGORY` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `CAT_URL`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `CAT_URL` (
  `CAT_ID` bigint(20) NOT NULL DEFAULT 0,
  `URL_NAME` varchar(255) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  PRIMARY KEY (`CAT_ID`,`URL_NAME`),
  KEY `URL_NAME` (`URL_NAME`),
  CONSTRAINT `CAT_URL_ibfk_1` FOREIGN KEY (`CAT_ID`) REFERENCES `CATEGORY` (`CAT_ID`),
  CONSTRAINT `CAT_URL_ibfk_2` FOREIGN KEY (`URL_NAME`) REFERENCES `URL` (`URL_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `CAT_URL`
--

LOCK TABLES `CAT_URL` WRITE;
/*!40000 ALTER TABLE `CAT_URL` DISABLE KEYS */;
INSERT INTO `CAT_URL` VALUES
(103,'/do/'),
(104,'/do/'),
(105,'/do/'),
(1002,'/do/'),
(1002,'/do/admin'),
(1002,'/do/admin/'),
(103,'/do/datafile'),
(1003,'/do/datafile'),
(1003,'/do/datafile/'),
(103,'/do/datafile/datafile'),
(1003,'/do/datafile/datafile'),
(103,'/do/datafile/datafile/'),
(104,'/do/datafile/datafile/'),
(1003,'/do/datafile/datafile/'),
(104,'/do/datafile/datafile/edit/'),
(103,'/do/datafile/metadata'),
(103,'/do/datafile/metadata/'),
(1001,'/do/monitoring'),
(105,'/do/monitoring/'),
(1001,'/do/monitoring/'),
(1004,'/do/transfer'),
(10005,'/do/transfer'),
(1004,'/do/transfer/'),
(10005,'/do/transfer/data/'),
(103,'/do/transfer/destination'),
(10005,'/do/transfer/destination'),
(103,'/do/transfer/destination/'),
(104,'/do/transfer/destination/'),
(1002,'/do/transfer/destination/'),
(104,'/do/transfer/destination/associations/'),
(104,'/do/transfer/destination/deletions/'),
(104,'/do/transfer/destination/edit/'),
(10052,'/do/transfer/destination/aviso_demo'),
(10052,'/do/transfer/destination/ecmwf_indexed_to_fdb'),
(10062,'/do/transfer/destination/ecmwf_indexed_to_fdb'),
(10052,'/do/transfer/destination/ecmwf_whole_to_fdb'),
(10063,'/do/transfer/destination/ecmwf_whole_to_fdb'),
(10052,'/do/transfer/destination/efas_iconeu_opendata'),
(10060,'/do/transfer/destination/efas_iconeu_opendata'),
(10052,'/do/transfer/destination/fdb_to_portal'),
(10064,'/do/transfer/destination/fdb_to_portal'),
(10052,'/do/transfer/destination/hourly_aq'),
(10055,'/do/transfer/destination/hourly_aq'),
(10052,'/do/transfer/destination/mqtt_demo'),
(10052,'/do/transfer/destination/hostsStatus/aviso_demo'),
(10052,'/do/transfer/destination/hostsStatus/ecmwf_indexed_to_fdb'),
(10062,'/do/transfer/destination/hostsStatus/ecmwf_indexed_to_fdb'),
(10052,'/do/transfer/destination/hostsStatus/ecmwf_whole_to_fdb'),
(10063,'/do/transfer/destination/hostsStatus/ecmwf_whole_to_fdb'),
(10052,'/do/transfer/destination/hostsStatus/efas_iconeu_opendata'),
(10060,'/do/transfer/destination/hostsStatus/efas_iconeu_opendata'),
(10052,'/do/transfer/destination/hostsStatus/fdb_to_portal'),
(10064,'/do/transfer/destination/hostsStatus/fdb_to_portal'),
(10052,'/do/transfer/destination/hostsStatus/hourly_aq'),
(10055,'/do/transfer/destination/hostsStatus/hourly_aq'),
(10052,'/do/transfer/destination/hostsStatus/mqtt_demo'),
(10052,'/do/transfer/destination/hostsStatus/s2s_kwbc_enfo'),
(10061,'/do/transfer/destination/hostsStatus/s2s_kwbc_enfo'),
(10052,'/do/transfer/destination/hostsStatus/wis2_sbo'),
(10059,'/do/transfer/destination/hostsStatus/wis2_sbo'),
(10052,'/do/transfer/destination/metadata/aviso_demo'),
(10052,'/do/transfer/destination/metadata/ecmwf_indexed_to_fdb'),
(10062,'/do/transfer/destination/metadata/ecmwf_indexed_to_fdb'),
(10052,'/do/transfer/destination/metadata/ecmwf_whole_to_fdb'),
(10063,'/do/transfer/destination/metadata/ecmwf_whole_to_fdb'),
(10052,'/do/transfer/destination/metadata/efas_iconeu_opendata'),
(10060,'/do/transfer/destination/metadata/efas_iconeu_opendata'),
(10052,'/do/transfer/destination/metadata/fdb_to_portal'),
(10064,'/do/transfer/destination/metadata/fdb_to_portal'),
(10052,'/do/transfer/destination/metadata/hourly_aq'),
(10055,'/do/transfer/destination/metadata/hourly_aq'),
(10052,'/do/transfer/destination/metadata/mqtt_demo'),
(10052,'/do/transfer/destination/metadata/s2s_kwbc_enfo'),
(10061,'/do/transfer/destination/metadata/s2s_kwbc_enfo'),
(10052,'/do/transfer/destination/metadata/wis2_sbo'),
(10059,'/do/transfer/destination/metadata/wis2_sbo'),
(10052,'/do/transfer/destination/operations/aviso_demo/'),
(10052,'/do/transfer/destination/operations/ecmwf_indexed_to_fdb/'),
(10062,'/do/transfer/destination/operations/ecmwf_indexed_to_fdb/'),
(10052,'/do/transfer/destination/operations/ecmwf_whole_to_fdb/'),
(10063,'/do/transfer/destination/operations/ecmwf_whole_to_fdb/'),
(10052,'/do/transfer/destination/operations/efas_iconeu_opendata/'),
(10060,'/do/transfer/destination/operations/efas_iconeu_opendata/'),
(10052,'/do/transfer/destination/operations/fdb_to_portal/'),
(10064,'/do/transfer/destination/operations/fdb_to_portal/'),
(10052,'/do/transfer/destination/operations/hourly_aq/'),
(10055,'/do/transfer/destination/operations/hourly_aq/'),
(10052,'/do/transfer/destination/operations/mqtt_demo/'),
(10052,'/do/transfer/destination/operations/s2s_kwbc_enfo/'),
(10061,'/do/transfer/destination/operations/s2s_kwbc_enfo/'),
(10052,'/do/transfer/destination/operations/wis2_sbo/'),
(10059,'/do/transfer/destination/operations/wis2_sbo/'),
(10052,'/do/transfer/destination/s2s_kwbc_enfo'),
(10061,'/do/transfer/destination/s2s_kwbc_enfo'),
(10052,'/do/transfer/destination/wis2_sbo'),
(10059,'/do/transfer/destination/wis2_sbo'),
(103,'/do/transfer/host'),
(104,'/do/transfer/host'),
(1004,'/do/transfer/host'),
(10005,'/do/transfer/host'),
(103,'/do/transfer/host/'),
(104,'/do/transfer/host/'),
(1004,'/do/transfer/host/'),
(10005,'/do/transfer/host/'),
(103,'/do/transfer/host/list'),
(104,'/do/transfer/host/list'),
(1004,'/do/transfer/host/list'),
(10005,'/do/transfer/host/list'),
(103,'/do/transfer/mapjson'),
(104,'/do/transfer/mapjson'),
(1004,'/do/transfer/mapjson'),
(10005,'/do/transfer/mapjson'),
(103,'/do/transfer/host/edit/'),
(104,'/do/transfer/host/edit/'),
(103,'/do/transfer/host/edit/geoIp'),
(105,'/do/transfer/host/edit/geoIp'),
(103,'/do/transfer/host/edit/getOutput/'),
(105,'/do/transfer/host/edit/getOutput/'),
(103,'/do/transfer/host/edit/getReport/'),
(105,'/do/transfer/host/edit/getReport/'),
(103,'/do/transfer/host/edit/resetStats/'),
(105,'/do/transfer/host/edit/resetStats/'),
(1005,'/do/transfer/method'),
(1005,'/do/transfer/method/'),
(1005,'/do/transfer/module'),
(1005,'/do/transfer/module/'),
(103,'/do/user'),
(1002,'/do/user'),
(103,'/do/user/'),
(1002,'/do/user/'),
(103,'/do/user/api'),
(1002,'/do/user/api'),
(103,'/do/user/api/'),
(1002,'/do/user/api/'),
(103,'/do/user/api/events'),
(1002,'/do/user/api/events'),
(104,'/do/user/api/edit/'),
(1002,'/do/user/rotationGrants/'),
(104,'/do/user/category/edit/'),
(104,'/do/user/event/edit/'),
(104,'/do/user/resource/edit/'),
(104,'/do/user/user/edit/');
/*!40000 ALTER TABLE `CAT_URL` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `CHANGE_LOG`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `CHANGE_LOG` (
  `CHL_ID` bigint(20) NOT NULL DEFAULT 0,
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `CHL_TIME` decimal(20,0) NOT NULL,
  `CHL_OLD_OBJECT` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `CHL_NEW_OBJECT` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `CHL_KEY_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `CHL_KEY_VALUE` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`CHL_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `COUNTRY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `COUNTRY` (
  `COU_ISO` char(2) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `COU_NAME` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  PRIMARY KEY (`COU_ISO`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `COUNTRY`
--

LOCK TABLES `COUNTRY` WRITE;
/*!40000 ALTER TABLE `COUNTRY` DISABLE KEYS */;
INSERT INTO `COUNTRY` VALUES
('ad','Andorra, Principality of'),
('ae','United Arab Emirates'),
('af','Afghanistan, Islamic State of'),
('ag','Antigua and Barbuda'),
('ai','Anguilla'),
('al','Albania'),
('am','Armenia'),
('an','Netherlands Antilles'),
('ao','Angola'),
('aq','Antarctica'),
('ar','Argentina'),
('as','American'),
('at','Austria'),
('au','Australia'),
('aw','Aruba'),
('az','Azerbaidjan'),
('ba','Bosnia-Herzegovina'),
('bb','Barbados'),
('bd','Bangladesh'),
('be','Belgium'),
('bf','Burkina'),
('bg','Bulgaria'),
('bh','Bahrain'),
('bi','Burundi'),
('bj','Benin'),
('bm','Bermuda'),
('bn','Brunei Darussalam'),
('bo','Bolivia'),
('br','Brazil'),
('bs','Bahamas'),
('bt','Bhutan'),
('bv','Bouvet Island'),
('bw','Botswana'),
('by','Belarus'),
('bz','Belize'),
('ca','Canada'),
('cc','Cocos (Keeling); Islands'),
('cd','Congo, The Democratic Republic of the'),
('cf','Central African Republic'),
('cg','Congo'),
('ch','Switzerland'),
('ci','Ivory Coast'),
('ck','Cook Islands'),
('cl','Chile'),
('cm','Cameroon'),
('cn','China'),
('co','Colombia'),
('cr','Costa'),
('cs','Serbia and Montenegro'),
('cu','Cuba'),
('cv','Cape Verde'),
('cx','Christmas Island'),
('cy','Cyprus'),
('cz','Czech Republic'),
('de','Germany'),
('dj','Djibouti'),
('dk','Denmark'),
('dm','Dominica'),
('do','Dominican Republic'),
('dz','Algeria'),
('ew','ECMWF'),
('ee','Estonia'),
('eg','Egypt'),
('eh','Western Sahara'),
('er','Eritrea'),
('es','Spain'),
('et','Ethiopia'),
('ex','International Organisations'),
('fi','Finland'),
('fj','Fiji'),
('fk','Falkland Islands'),
('fm','Micronesia'),
('fo','Faroe Islands'),
('fr','France'),
('fx','France European Territory'),
('ga','Gabon'),
('gb','Great Britain'),
('gd','Grenada'),
('ge','Georgia'),
('gf','French Guyana'),
('gh','Ghana'),
('gi','Gibraltar'),
('gl','Greenland'),
('gm','Gambia'),
('gn','Guinea'),
('gp','Guadeloupe'),
('gq','Equatorial Guinea'),
('gr','Greece'),
('gs','S. Georgia & S. Sandwich Isls.'),
('gt','Guatemala'),
('gu','Guam'),
('gw','Guinea Bissau'),
('gy','Guyana'),
('hk','Hong Kong'),
('hm','Heard and McDonald Islands'),
('hn','Honduras'),
('hr','Croatia'),
('ht','Haiti'),
('hu','Hungary'),
('id','Indonesia'),
('ie','Ireland'),
('il','Israel'),
('in','India'),
('io','British Indian Ocean Territory'),
('iq','Iraq'),
('ir','Iran'),
('is','Iceland'),
('it','Italy'),
('jm','Jamaica'),
('jo','Jordan'),
('jp','Japan'),
('ke','Kenya'),
('kg','Kyrgyz Republic'),
('kh','Cambodia, Kingdom of'),
('ki','Kiribati'),
('km','Comoros'),
('kn','Saint Kitts & Nevis Anguilla'),
('kp','North Korea'),
('kr','South Korea'),
('kw','Kuwait'),
('ky','Cayman Islands'),
('kz','Kazakhstan'),
('la','Laos'),
('lb','Lebanon'),
('lc','Saint Lucia'),
('li','Liechtenstein'),
('lk','Sri Lanka'),
('lr','Liberia'),
('ls','Lesotho'),
('lt','Lithuania'),
('lu','Luxembourg'),
('lv','Latvia'),
('ly','Libya'),
('ma','Morocco'),
('mc','Monaco'),
('md','Moldavia'),
('me','Montenegro'),
('mg','Madagascar'),
('mh','Marshall Islands'),
('mk','Macedonia'),
('ml','Mali'),
('mm','Myanmar'),
('mn','Mongolia'),
('mo','Macau'),
('mp','Northern Mariana Islands'),
('mq','Martinique'),
('mr','Mauritania'),
('ms','Montserrat'),
('mt','Malta'),
('mu','Mauritius'),
('mv','Maldives'),
('mw','Malawi'),
('mx','Mexico'),
('my','Malaysia'),
('mz','Mozambique'),
('na','Namibia'),
('nc','New Caledonia'),
('ne','Niger'),
('nf','Norfolk Island'),
('ng','Nigeria'),
('ni','Nicaragua'),
('nl','Netherlands'),
('no','Norway'),
('np','Nepal'),
('nr','Nauru'),
('nt','Neutral Zone'),
('nu','Niue'),
('nz','New Zealand'),
('om','Oman'),
('pa','Panama'),
('pe','Peru'),
('pf','Polynesia'),
('pg','Papua New Guinea'),
('ph','Philippines'),
('pk','Pakistan'),
('pl','Poland'),
('pm','Saint Pierre and Miquelon'),
('pn','Pitcairn Island'),
('pr','Puerto Rico'),
('pt','Portugal'),
('pw','Palau'),
('py','Paraguay'),
('qa','Qatar'),
('re','Reunion'),
('ro','Romania'),
('rs','Serbia'),
('ru','Russian Federation'),
('rw','Rwanda'),
('sa','Saudi Arabia'),
('sb','Solomon Islands'),
('sc','Seychelles'),
('sd','Sudan'),
('se','Sweden'),
('sg','Singapore'),
('sh','Saint Helena'),
('si','Slovenia'),
('sj','Svalbard and Jan Mayen Islands'),
('sk','Slovak Republic'),
('sl','Sierra Leone'),
('sm','San Marino'),
('sn','Senegal'),
('so','Somalia'),
('sr','Suriname'),
('st','Saint Tome and Principe'),
('su','Former USSR'),
('sv','El Salvador'),
('sy','Syria'),
('sz','Swaziland'),
('tc','Turks and Caicos Islands'),
('td','Chad'),
('tf','French Southern Territories'),
('tg','Togo'),
('th','Thailand'),
('tj','Tadjikistan'),
('tk','Tokelau'),
('tm','Turkmenistan'),
('tn','Tunisia'),
('to','Tonga'),
('tp','East Timor'),
('tr','Turkey'),
('tt','Trinidad and Tobago'),
('tv','Tuvalu'),
('tw','Taiwan'),
('tz','Tanzania'),
('ua','Ukraine'),
('ug','Uganda'),
('uk','United Kingdom'),
('um','USA Minor Outlying Islands'),
('us','United States'),
('uy','Uruguay'),
('uz','Uzbekistan'),
('va','Holy See'),
('vc','Saint Vincent & Grenadines'),
('ve','Venezuela'),
('vg','Virgin Islands British'),
('vi','Virgin Islands USA'),
('vn','Vietnam'),
('vu','Vanuatu'),
('wf','Wallis and Futuna Islands'),
('ws','Samoa'),
('xk','Kosovo'),
('ye','Yemen'),
('yt','Mayotte'),
('za','South Africa'),
('zm','Zambia'),
('zr','Zaire'),
('zw','Zimbabwe');
/*!40000 ALTER TABLE `COUNTRY` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `DATA_FILE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `DATA_FILE` (
  `DAF_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `TRG_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `MOV_ID` decimal(10,0) DEFAULT NULL,
  `DAF_ARRIVED_TIME` decimal(20,0) DEFAULT NULL,
  `DAF_ORIGINAL` varchar(255) DEFAULT NULL,
  `DAF_SOURCE` varchar(256) DEFAULT NULL,
  `DAF_SIZE` bigint(20) DEFAULT NULL,
  `DAF_META_STREAM` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DAF_META_TARGET` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DAF_META_TIME` varchar(16) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DAF_DELETE_ORIGINAL` smallint(6) NOT NULL DEFAULT 0,
  `DAF_TIME_STEP` bigint(20) NOT NULL DEFAULT 0,
  `DAF_TIME_BASE` decimal(20,0) NOT NULL DEFAULT 0,
  `DAF_TIME_FILE` decimal(20,0) DEFAULT NULL,
  `DAF_DELETED` smallint(6) NOT NULL DEFAULT 0,
  `DAF_REMOVED` smallint(6) NOT NULL DEFAULT 0,
  `DAF_META_TYPE` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DAF_DOWNLOADED` smallint(6) DEFAULT NULL,
  `DAF_ECAUTH_HOST` varchar(32) DEFAULT NULL,
  `DAF_ECAUTH_USER` varchar(32) DEFAULT NULL,
  `DAF_FILTER_TIME` decimal(20,0) DEFAULT NULL,
  `DAF_FILTER_NAME` varchar(16) DEFAULT NULL,
  `DAF_CHECKSUM` varchar(255) DEFAULT NULL,
  `DAF_FILE_SYSTEM` decimal(2,0) DEFAULT NULL,
  `DAF_FILE_INSTANCE` decimal(5,0) DEFAULT NULL,
  `DAF_GET_HOST` varchar(32) DEFAULT NULL,
  `DAF_GET_TIME` decimal(20,0) DEFAULT NULL,
  `DAF_GET_DURATION` bigint(20) DEFAULT NULL,
  `DAF_GET_COMPLETE_DURATION` bigint(20) DEFAULT NULL,
  `DAF_GROUP_BY` varchar(64) DEFAULT NULL,
  `DAF_STANDBY` smallint(6) DEFAULT NULL,
  `DAF_FILTER_SIZE` bigint(20) DEFAULT NULL,
  `HOS_NAME_FOR_ACQUISITION` decimal(10,0) DEFAULT NULL,
  `DAF_INDEX` decimal(10,0) DEFAULT NULL,
  `DAF_CALLER` varchar(2048) DEFAULT NULL,
  `DAF_REMOTE_HOST` varchar(32) DEFAULT NULL,
  PRIMARY KEY (`DAF_ID`),
  KEY `TRG_NAME` (`TRG_NAME`),
  KEY `MOV_ID` (`MOV_ID`),
  KEY `DATA_FILE_ibfk_3` (`HOS_NAME_FOR_ACQUISITION`),
  KEY `DATA_FILE_ibfk_7` (`DAF_DELETED`,`DAF_DOWNLOADED`,`DAF_GROUP_BY`),
  KEY `DATA_FILE_ibfk_8` (`DAF_DELETED`,`DAF_REMOVED`),
  KEY `disseminationSchedule` (`DAF_DOWNLOADED`,`HOS_NAME_FOR_ACQUISITION`,`DAF_GROUP_BY`),
  CONSTRAINT `DATA_FILE_ibfk_1` FOREIGN KEY (`TRG_NAME`) REFERENCES `TRANSFER_GROUP` (`TRG_NAME`),
  CONSTRAINT `DATA_FILE_ibfk_2` FOREIGN KEY (`MOV_ID`) REFERENCES `MONITORING_VALUE` (`MOV_ID`),
  CONSTRAINT `DATA_FILE_ibfk_3` FOREIGN KEY (`HOS_NAME_FOR_ACQUISITION`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `DATA_TRANSFER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `DATA_TRANSFER` (
  `DAT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `DAF_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `TRS_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_NAME` decimal(10,0) DEFAULT NULL,
  `STA_CODE` varchar(4) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `MOV_ID` decimal(10,0) DEFAULT NULL,
  `DAT_UNIQUE_KEY` varchar(512) DEFAULT NULL,
  `DAT_TARGET` varchar(256) DEFAULT NULL,
  `DAT_DELIVERED_NAME` text DEFAULT NULL,
  `DAT_IDENTITY` varchar(256) DEFAULT NULL,
  `DAT_PRIORITY` decimal(10,0) NOT NULL DEFAULT 0,
  `DAT_SCHEDULED_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `DAT_RETRY_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_EXPIRY_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_START_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_START_COUNT` decimal(10,0) NOT NULL DEFAULT 0,
  `DAT_FINISH_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_COMMENT` varchar(255) DEFAULT NULL,
  `DAT_SENT` bigint(20) NOT NULL DEFAULT 0,
  `DAT_DURATION` bigint(20) NOT NULL DEFAULT 0,
  `DAT_DELETED` smallint(6) NOT NULL DEFAULT 0,
  `DAT_REQUEUE_COUNT` decimal(10,0) NOT NULL DEFAULT 0,
  `DAT_QUEUE_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `DAT_USER_STATUS` varchar(32) DEFAULT NULL,
  `DAT_FAILED_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_REQUEUE_HISTORY` decimal(10,0) NOT NULL DEFAULT 0,
  `DAT_FIRST_FINISH_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_TIME_BASE` decimal(20,0) NOT NULL DEFAULT 0,
  `DAT_TIME_STEP` bigint(20) NOT NULL DEFAULT 0,
  `DAT_SIZE` bigint(20) DEFAULT NULL,
  `DAT_PUT_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_REPLICATED` smallint(6) DEFAULT NULL,
  `DAT_REPLICATE_TIME` decimal(20,0) DEFAULT NULL,
  `TRS_NAME_ORIGINAL` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DAT_REPLICATE_COUNT` decimal(10,0) DEFAULT NULL,
  `DAT_BACKUP` smallint(6) DEFAULT NULL,
  `DAT_BACKUP_TIME` decimal(20,0) DEFAULT NULL,
  `DAT_PROXY_TIME` decimal(20,0) DEFAULT NULL,
  `HOS_NAME_PROXY` decimal(10,0) DEFAULT NULL,
  `HOS_NAME_BACKUP` decimal(10,0) DEFAULT NULL,
  `DAT_ASAP` smallint(6) NOT NULL DEFAULT 0,
  `DAT_EVENT` smallint(6) NOT NULL DEFAULT 0,
  `DAT_GROUP_BY` varchar(64) DEFAULT NULL,
  `DAT_NOTIFICATION_REVISION` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`DAT_ID`),
  KEY `DAF_ID` (`DAF_ID`),
  KEY `TRS_NAME` (`TRS_NAME`),
  KEY `DES_NAME` (`DES_NAME`),
  KEY `HOS_NAME` (`HOS_NAME`),
  KEY `STA_CODE` (`STA_CODE`),
  KEY `MOV_ID` (`MOV_ID`),
  KEY `DATA_TRANSFER_DAT_UNIQUE_KEY_IDX` (`DAT_UNIQUE_KEY`),
  KEY `DATA_TRANSFER_ibfk_1` (`DES_NAME`,`DAT_IDENTITY`),
  KEY `DATA_TRANSFER_DESTINATION_EXT_IDX` (`STA_CODE`,`DAT_DELETED`,`DAT_QUEUE_TIME`),
  KEY `schedulerRequest` (`STA_CODE`,`DAT_DELETED`,`DES_NAME`),
  KEY `DATA_TRANSFER_DAT_TIME_BASE_IDX` (`DAT_TIME_BASE`),
  KEY `asapRequest` (`DAT_ASAP`,`STA_CODE`,`DAT_QUEUE_TIME`),
  KEY `destinationFilters` (`DES_NAME`,`DAT_TIME_BASE`,`STA_CODE`,`DAF_ID`),
  KEY `listIndex` (`DES_NAME`,`STA_CODE`,`DAT_SCHEDULED_TIME`,`DAT_DELETED`,`DAT_TARGET`),
  KEY `listTargetIndex` (`DES_NAME`,`DAT_DELETED`,`DAT_TARGET`,`STA_CODE`,`DAT_QUEUE_TIME`),
  KEY `replicateRequest2` (`STA_CODE`,`DAT_DELETED`,`DAT_EXPIRY_TIME`),
  KEY `disseminationDownload` (`STA_CODE`,`DAT_DELETED`,`DAT_GROUP_BY`,`DAT_QUEUE_TIME`,`DAT_ID`),
  KEY `disseminationGroupBy` (`DAF_ID`,`DAT_DELETED`,`STA_CODE`),
  CONSTRAINT `DATA_TRANSFER_ibfk_1` FOREIGN KEY (`DAF_ID`) REFERENCES `DATA_FILE` (`DAF_ID`),
  CONSTRAINT `DATA_TRANSFER_ibfk_2` FOREIGN KEY (`TRS_NAME`) REFERENCES `TRANSFER_SERVER` (`TRS_NAME`),
  CONSTRAINT `DATA_TRANSFER_ibfk_3` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`),
  CONSTRAINT `DATA_TRANSFER_ibfk_4` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`),
  CONSTRAINT `DATA_TRANSFER_ibfk_6` FOREIGN KEY (`MOV_ID`) REFERENCES `MONITORING_VALUE` (`MOV_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Trigger structure for table `DATA_TRANSFER`
--

CREATE TRIGGER `notification_transfer_revision`
BEFORE UPDATE ON `DATA_TRANSFER` FOR EACH ROW
SET NEW.DAT_NOTIFICATION_REVISION =
  IF(OLD.DAT_NOTIFICATION_REVISION > 0 AND NEW.DAT_NOTIFICATION_REVISION = OLD.DAT_NOTIFICATION_REVISION,
     OLD.DAT_NOTIFICATION_REVISION + 1, NEW.DAT_NOTIFICATION_REVISION);

--
-- Table structure for table `DESTINATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `DESTINATION` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `COU_ISO` char(2) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `DES_ON_HOST_FAILURE` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_IF_TARGET_EXIST` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_MAX_CONNECTIONS` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_RETRY_COUNT` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_RETRY_FREQUENCY` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_MAX_START` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_START_FREQUENCY` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_KEEP_IN_SPOOL` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_USER_MAIL` varchar(64) DEFAULT NULL,
  `DES_MAIL_ON_UPDATE` smallint(6) NOT NULL DEFAULT 0,
  `DES_MAIL_ON_START` smallint(6) NOT NULL DEFAULT 0,
  `DES_MAIL_ON_END` smallint(6) NOT NULL DEFAULT 0,
  `DES_MAIL_ON_ERROR` smallint(6) NOT NULL DEFAULT 0,
  `DES_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `DES_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `DES_TRANSFER_RATE` bigint(20) DEFAULT NULL,
  `DES_RESET_FREQUENCY` bigint(20) NOT NULL DEFAULT 0,
  `DES_UPDATE` decimal(20,0) DEFAULT NULL,
  `DES_MAX_REQUEUE` decimal(10,0) NOT NULL DEFAULT 0,
  `SCV_ID` decimal(10,0) DEFAULT NULL,
  `DES_MAX_PENDING` decimal(10,0) NOT NULL DEFAULT 0,
  `DES_STOP_IF_DIRTY` smallint(6) NOT NULL DEFAULT 0,
  `STA_CODE` varchar(4) NOT NULL DEFAULT '',
  `DES_USER_STATUS` varchar(32) DEFAULT NULL,
  `DES_MONITOR` smallint(6) NOT NULL DEFAULT 0,
  `DES_FORCE_PROXY` smallint(6) NOT NULL DEFAULT 0,
  `DES_TYPE` bigint(20) NOT NULL DEFAULT 0,
  `DES_FILTER_NAME` varchar(16) DEFAULT NULL,
  `HOS_NAME_FOR_SOURCE` decimal(10,0) DEFAULT NULL,
  `DES_ACQUISITION` smallint(6) DEFAULT NULL,
  `DES_MAX_INACTIVITY` bigint(20) DEFAULT 0,
  `DES_MAX_FILE_SIZE` bigint(20) NOT NULL DEFAULT -1,
  `DES_BACKUP` smallint(6) DEFAULT NULL,
  `DES_DATE_FORMAT` varchar(32) DEFAULT NULL,
  `DES_GROUPBY_DATE` smallint(6) DEFAULT NULL,
  `TRG_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `DES_DATA` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`DES_NAME`),
  KEY `ECU_NAME` (`ECU_NAME`),
  KEY `COU_ISO` (`COU_ISO`),
  KEY `DESTINATION_ibfk_3` (`HOS_NAME_FOR_SOURCE`),
  KEY `destinationFilterIdx` (`DES_FILTER_NAME`),
  KEY `TRG_NAME` (`TRG_NAME`),
  KEY `SCV_ID` (`SCV_ID`),
  CONSTRAINT `DESTINATION_ibfk_1` FOREIGN KEY (`ECU_NAME`) REFERENCES `ECUSER` (`ECU_NAME`),
  CONSTRAINT `DESTINATION_ibfk_2` FOREIGN KEY (`COU_ISO`) REFERENCES `COUNTRY` (`COU_ISO`),
  CONSTRAINT `DESTINATION_ibfk_3` FOREIGN KEY (`HOS_NAME_FOR_SOURCE`) REFERENCES `HOST` (`HOS_NAME`),
  CONSTRAINT `DESTINATION_ibfk_4` FOREIGN KEY (`TRG_NAME`) REFERENCES `TRANSFER_GROUP` (`TRG_NAME`),
  CONSTRAINT `DESTINATION_ibfk_5` FOREIGN KEY (`SCV_ID`) REFERENCES `SCHEDULER_VALUE` (`SCV_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `DESTINATION`
--

LOCK TABLES `DESTINATION` WRITE;
/*!40000 ALTER TABLE `DESTINATION` DISABLE KEYS */;
INSERT INTO `DESTINATION` VALUES
('aviso_demo','admin','ex',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Data Portal upload destination for demonstrating Aviso watch and replay notifications',0,1200000,0,0,NULL,10000,0,'STOP','admin',1,0,0,'none',NULL,0,0,-1,0,'yyyyMMdd',0,'internet','incoming.event = \"yes\"\nnotification.aviso = \"yes\"\nnotification.captureMode = \"strict\"\nscheduler.standby = \"yes\"\n###### END-OF-PROPERTIES ######\n'),
('ecmwf_indexed_to_fdb','admin','ex',0,0,1,0,30000,2,600000,0,NULL,0,0,0,0,1,'ECMWF Open Data: indexed IFS 6-hour 2-metre temperature into the local FDB',0,1200000,NULL,0,NULL,10,0,'STOP','admin',0,0,0,'none',NULL,1,0,134217728,0,'yyyyMMdd',0,'internet','###### END-OF-PROPERTIES ######\n'),
('ecmwf_whole_to_fdb','admin','ex',0,0,1,0,30000,2,600000,0,NULL,0,0,0,0,1,'ECMWF Open Data: complete IFS 0-hour GRIB2 product into the local FDB',0,1200000,NULL,0,NULL,10,0,'STOP','admin',0,0,0,'none',NULL,1,0,134217728,0,'yyyyMMdd',0,'internet','###### END-OF-PROPERTIES ######\n'),
('efas_iconeu_opendata','anonymous','de',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Acquisition of DWD ICON-EU forecasts for EFAS [328 files (344,05 MB) per day]',0,1200000,1759154183598,0,14,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = \"yes\"\n###### END-OF-PROPERTIES ######\n'),
('fdb_to_portal','admin','ex',0,0,1,0,30000,2,600000,0,NULL,0,0,0,0,1,'IFS 0-hour and 6-hour 2-metre-temperature selections from the local FDB to the Data Portal',0,1200000,NULL,0,NULL,10,0,'STOP','admin',0,0,0,'none',NULL,1,0,134217728,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n'),
('hourly_aq','anonymous','us',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Acquisition of hourly_aq data in the ASCII format from USEPA [24 files (17,21 MB) per day]',0,1200000,1759154573465,0,9,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','mqtt.contentType = \"application/json\"\nmqtt.expiryInterval = \"PT48H\"\nmqtt.publish = \"yes\"\nmqtt.retain = \"yes\"\nscheduler.standby = \"yes\"\n###### END-OF-PROPERTIES ######\n// Variables substituted at runtime: $filename, $filesize, $destination, $date, $time,\n// $timefile (ms epoch), $uuid, $checksum, $movername, $datatransferid\nvar destination = "$destination";\nvar filename = "$filename";\nvar filesize = $filesize;\nvar pubtime = new Date($timefile).toISOString();\nvar dataId = destination + "/" + filename;\n// Host/ports used to build access URLs - adjust if not using standalone defaults\nvar host = "localhost";\nvar httpsPort = 7443;\nvar sftpPort = 7022;\nvar baseUrl = "https://" + host + ":" + httpsPort + "/";\nvar s3Url = "https://" + host + ":" + httpsPort + "/s3/";\nvar sftpUrl = "sftp://test@" + host + ":" + sftpPort + "/";\nreturn {\n  mqtt: {\n    payload: JSON.stringify({\n      id: "$uuid",\n      type: "Feature",\n      geometry: null,\n      properties: {\n        datetime: pubtime,\n        pubtime: pubtime,\n        data_id: dataId,\n        content_length: filesize\n      },\n      links: [\n        { rel: "canonical", type: "application/octet-stream", length: filesize,\n          href: baseUrl + filename, title: "Download via HTTPS" },\n        { rel: "alternate", type: "application/octet-stream", length: filesize,\n          href: sftpUrl + filename, title: "Download via SFTP" },\n        { rel: "alternate", type: "application/octet-stream", length: filesize,\n          href: s3Url + filename, title: "Download via S3" }\n      ]\n    })\n  }\n};\n'),
('mqtt_demo','admin','ex',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Data Portal upload destination for demonstrating MQTT event notifications',0,1200000,0,0,NULL,10000,0,'STOP','admin',1,0,0,'none',NULL,0,0,-1,0,'yyyyMMdd',0,'internet','incoming.event = \"yes\"\nscheduler.standby = \"yes\"\nmqtt.contentType = \"application/json\"\nmqtt.expiryInterval = \"PT48H\"\nmqtt.publish = \"yes\"\nmqtt.qos = \"1\"\nmqtt.retain = \"no\"\nmqtt.topic = \"openecpds/demo/\"\nmqtt.inlineMaxBytes = \"16384\"\n###### END-OF-PROPERTIES ######\n// Public endpoints: standalone defaults. Eclipse uses ports 4443 and 4022.\nvar httpsBase = \"https://localhost:7443\";\nvar sftpBase = \"sftp://localhost:7022\";\nvar s3Endpoint = \"https://localhost:7443/s3\";\nvar s3Bucket = \"test\";\nvar file = JSON.parse(mqttEventJson);\nfunction segment(value) {\n  return encodeURIComponent(value).replace(/[!\\x27()*]/g, function(c) {\n    return \"%\" + c.charCodeAt(0).toString(16).toUpperCase();\n  });\n}\nvar target = file.filename.replace(/^\\/+/, \"\");\nvar parts = target.split(\"/\");\nif (!target || parts.some(function(part) { return !part || part === \".\" || part === \"..\"; })) {\n  throw new Error(\"Invalid portal file path\");\n}\nvar path = segment(file.destination) + \"/\" + parts.map(segment).join(\"/\");\nreturn {\n  mqtt: {\n    payload: JSON.stringify({\n      id: file.id,\n      event: \"file-uploaded\",\n      source: \"open-ecpds-demo\",\n      published_at: file.publishedAt,\n      expires_at: file.expiresAt,\n      content: file.contentBase64 === undefined ? undefined : {\n        encoding: \"base64\", type: \"application/octet-stream\", data: file.contentBase64\n      },\n      file: {\n        destination: file.destination,\n        name: file.filename,\n        size: file.size,\n        data_file_id: file.dataFileId,\n        transfer_id: file.transferId\n      },\n      links: [\n        { rel: \"canonical\", protocol: \"https\", type: \"application/octet-stream\",\n          length: file.size, href: httpsBase + \"/ecpds/data/file/\" + path,\n          title: \"Download via HTTPS (authentication required)\" },\n        { rel: \"alternate\", protocol: \"sftp\", type: \"application/octet-stream\",\n          length: file.size, href: sftpBase + \"/\" + path,\n          title: \"Download via SFTP (authentication required)\" },\n        { rel: \"alternate\", protocol: \"s3\", type: \"application/octet-stream\",\n          length: file.size, href: s3Endpoint + \"/\" + segment(s3Bucket) + \"/\" + path,\n          endpoint: s3Endpoint, bucket: s3Bucket, key: file.destination + \"/\" + target,\n          title: \"Download via S3 (signed request required)\" }\n      ]\n    })\n  }\n};\n'),
('s2s_kwbc_enfo','anonymous','de',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'S2S project, Ensemble Forecast from NCEP [16 files (2,64 GB) per day]',0,1200000,1759156182523,0,15,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',1,'internet','scheduler.standby = \"yes\"\n###### END-OF-PROPERTIES ######\n'),
('wis2_sbo','admin','ex',0,0,10,-1,60000,5,600000,0,'admin@ecmwf.int',0,0,0,0,1,'WIS2 surface data acq [~50K files (~60 MB) per day]',0,1200000,1759154285020,4,13,10000,0,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = \"yes\"\n###### END-OF-PROPERTIES ######\n');
/*!40000 ALTER TABLE `DESTINATION` ENABLE KEYS */;
UNLOCK TABLES;

CREATE TABLE `GRIB_DESTINATION` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `GDS_ENABLED` smallint NOT NULL DEFAULT 0,
  `GDS_TOKEN` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (`DES_NAME`)
) ENGINE=InnoDB;
INSERT INTO GRIB_DESTINATION SELECT DES_NAME, 0, REPLACE(UUID(),'-','') FROM DESTINATION;
CREATE TABLE `GRIB_SNAPSHOT_JOB` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DAT_ID` decimal(20,0) NOT NULL,
  `DAF_ID` decimal(20,0) NOT NULL,
  `GSP_INSTANCE` int NOT NULL,
  `GJB_REVISION` bigint NOT NULL,
  `GJB_NEXT` bigint NOT NULL,
  PRIMARY KEY (`DES_NAME`,`DAT_ID`,`DAF_ID`,`GSP_INSTANCE`),
  KEY (`GJB_NEXT`)
) ENGINE=InnoDB;
CREATE TABLE `GRIB_SNAPSHOT` (
  `GSP_SEQUENCE` bigint unsigned NOT NULL AUTO_INCREMENT,
  `GSP_ID` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DAT_ID` decimal(20,0) NOT NULL,
  `DAF_ID` decimal(20,0) NOT NULL,
  `GSP_INSTANCE` int NOT NULL,
  `GSP_TARGET` varchar(1024) CHARACTER SET latin1 COLLATE latin1_swedish_ci NOT NULL,
  `GSP_TIME_BASE` decimal(20,0) NOT NULL,
  `GSP_PATH` varchar(1100) CHARACTER SET latin1 COLLATE latin1_swedish_ci NOT NULL,
  `GSP_DES_TOKEN` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `GSP_SHA256` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `GSP_MOVER` varchar(32) DEFAULT NULL,
  `GSP_ARTIFACT` varchar(255) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `GSP_DEFINITIONS_SHA256` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `GSP_EXPIRY` bigint NOT NULL,
  `GSP_READY` smallint NOT NULL DEFAULT 0,
  `GSP_SOURCE_SIZE` bigint NOT NULL DEFAULT 0,
  `GSP_INDEX_SIZE` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`GSP_SEQUENCE`),
  UNIQUE KEY (`GSP_ID`),
  KEY (`GSP_EXPIRY`)
) ENGINE=InnoDB;
CREATE TABLE `GRIB_SNAPSHOT_HEAD` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DAT_ID` decimal(20,0) NOT NULL,
  `DAF_ID` decimal(20,0) NOT NULL,
  `GSP_INSTANCE` int NOT NULL,
  `GSP_SEQUENCE` bigint unsigned NOT NULL,
  `GSP_ID` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (`DES_NAME`,`DAT_ID`,`DAF_ID`,`GSP_INSTANCE`),
  FOREIGN KEY (`GSP_ID`) REFERENCES `GRIB_SNAPSHOT` (`GSP_ID`) ON DELETE CASCADE
) ENGINE=InnoDB;
DELIMITER //
CREATE TRIGGER `grib_transfer_insert_guard` BEFORE INSERT ON `DATA_TRANSFER` FOR EACH ROW
BEGIN
  DECLARE reserved smallint DEFAULT 1;
  IF NEW.DAT_TARGET LIKE '%.index' THEN
    SELECT GDS_ENABLED INTO reserved FROM GRIB_DESTINATION WHERE DES_NAME=NEW.DES_NAME LOCK IN SHARE MODE;
    IF reserved=1 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='GRIB index namespace is reserved';
    END IF;
  END IF;
END//
-- Keep notification_transfer_revision as the only BEFORE UPDATE trigger.
-- InnoDB rolls back updates rejected by this AFTER UPDATE namespace guard.
CREATE TRIGGER `grib_transfer_update_guard` AFTER UPDATE ON `DATA_TRANSFER` FOR EACH ROW
BEGIN
  DECLARE reserved smallint DEFAULT 1;
  IF (NOT (BINARY OLD.DAT_TARGET <=> BINARY NEW.DAT_TARGET)
        OR NOT (BINARY OLD.DES_NAME <=> BINARY NEW.DES_NAME))
      AND NEW.DAT_TARGET LIKE '%.index' THEN
    SELECT GDS_ENABLED INTO reserved FROM GRIB_DESTINATION WHERE DES_NAME=NEW.DES_NAME LOCK IN SHARE MODE;
    IF reserved=1 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='GRIB index namespace is reserved';
    END IF;
  END IF;
END//
CREATE TRIGGER `grib_destination_activation_guard` BEFORE UPDATE ON `GRIB_DESTINATION` FOR EACH ROW
BEGIN
  DECLARE conflict decimal(20,0) DEFAULT NULL;
  IF NEW.GDS_ENABLED=1 AND OLD.GDS_ENABLED=0 THEN
    SELECT DAT_ID INTO conflict FROM DATA_TRANSFER WHERE DES_NAME=NEW.DES_NAME
      AND DAT_TARGET LIKE '%.index' LIMIT 1 FOR UPDATE;
    IF conflict IS NOT NULL THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Destination has existing index targets';
    END IF;
  END IF;
END//
CREATE TRIGGER `grib_destination_insert` AFTER INSERT ON `DESTINATION` FOR EACH ROW
INSERT INTO GRIB_DESTINATION VALUES (NEW.DES_NAME,0,REPLACE(UUID(),'-',''))//
CREATE TRIGGER `grib_destination_delete` AFTER DELETE ON `DESTINATION` FOR EACH ROW
DELETE FROM GRIB_DESTINATION WHERE DES_NAME=OLD.DES_NAME//
DELIMITER ;

--
-- Table structure for table `DES_ECU`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `DES_ECU` (
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  PRIMARY KEY (`ECU_NAME`,`DES_NAME`),
  KEY `DES_NAME` (`DES_NAME`),
  CONSTRAINT `DES_ECU_ibfk_1` FOREIGN KEY (`ECU_NAME`) REFERENCES `ECUSER` (`ECU_NAME`),
  CONSTRAINT `DES_ECU_ibfk_2` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `ECTRANS_MODULE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `ECTRANS_MODULE` (
  `ECM_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ECM_CLASSE` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `ECM_ARCHIVE` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `ECM_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`ECM_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ECTRANS_MODULE`
--

LOCK TABLES `ECTRANS_MODULE` WRITE;
/*!40000 ALTER TABLE `ECTRANS_MODULE` DISABLE KEYS */;
INSERT INTO `ECTRANS_MODULE` VALUES
('azure','ecmwf.common.ectrans.module.AzureModule','${mover.dir}/lib/ectrans/azure',1),
('fdb','ecmwf.common.ectrans.module.FdbModule','${mover.dir}/lib/ectrans',1),
('ftp','ecmwf.common.ectrans.module.FtpModule','${mover.dir}/lib/ectrans',1),
('ftps','ecmwf.common.ectrans.module.FtpsModule','${mover.dir}/lib/ectrans',1),
('gcs','ecmwf.common.ectrans.module.GcsModule','${mover.dir}/lib/ectrans/gcs',1),
('http','ecmwf.common.ectrans.module.HttpModule','${mover.dir}/lib/ectrans',1),
('portal','ecmwf.common.ectrans.module.PortalModule','${mover.dir}/lib/ectrans',1),
('s3','ecmwf.common.ectrans.module.AmazonS3Module','${mover.dir}/lib/ectrans',1),
('sftp','ecmwf.common.ectrans.module.JSftpModule','${mover.dir}/lib/ectrans',1),
('test','ecmwf.common.ectrans.module.TestModule','${mover.dir}/lib/ectrans',1),
('webdav','ecmwf.common.ectrans.module.WebDavModule','${mover.dir}/lib/ectrans',1);
/*!40000 ALTER TABLE `ECTRANS_MODULE` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ECUSER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `ECUSER` (
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ECU_UID` bigint(20) NOT NULL DEFAULT 0,
  `ECU_GID` bigint(20) NOT NULL DEFAULT 0,
  `ECU_DIR` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `ECU_SHELL` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `ECU_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  PRIMARY KEY (`ECU_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ECUSER`
--

LOCK TABLES `ECUSER` WRITE;
/*!40000 ALTER TABLE `ECUSER` DISABLE KEYS */;
INSERT INTO `ECUSER` VALUES
('admin',-1,-1,'/','/bin/sh','admin'),
('anonymous',-1,-1,'/','/bin/sh','anonymous'),
('monitor',-1,-1,'/','/bin/sh','monitor'),
('operator',-1,-1,'/','/bin/sh','operator');
/*!40000 ALTER TABLE `ECUSER` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `EVENT`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `EVENT` (
  `EVE_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `ACT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `EVE_DATE` date NOT NULL DEFAULT '0000-00-00',
  `EVE_TIME` time NOT NULL DEFAULT '00:00:00',
  `EVE_ACTION` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `EVE_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `EVE_ERROR` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`EVE_ID`),
  KEY `ACT_ID` (`ACT_ID`),
  KEY `EVE_DATE_ACT_ID` (`EVE_DATE`,`ACT_ID`),
  CONSTRAINT `EVENT_ibfk_1` FOREIGN KEY (`ACT_ID`) REFERENCES `ACTIVITY` (`ACT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `HOST`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `HOST` (
  `HOS_NAME` decimal(10,0) NOT NULL DEFAULT 0,
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TME_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_LOGIN` varchar(64) DEFAULT NULL,
  `HOS_PASSWD` varchar(64) DEFAULT NULL,
  `HOS_MAX_CONNECTIONS` decimal(10,0) NOT NULL DEFAULT 0,
  `HOS_RETRY_COUNT` decimal(10,0) NOT NULL DEFAULT 0,
  `HOS_RETRY_FREQUENCY` decimal(10,0) NOT NULL DEFAULT 0,
  `HOS_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `HOS_HOST` varchar(255) DEFAULT NULL,
  `HOS_DIR` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `HOS_DATA` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `HOS_CHECK` smallint(6) NOT NULL DEFAULT 0,
  `HOS_CHECK_FREQUENCY` bigint(20) NOT NULL DEFAULT 0,
  `HOS_CHECK_FILENAME` varchar(255) DEFAULT NULL,
  `HOS_MAIL_ON_SUCCESS` smallint(6) NOT NULL DEFAULT 0,
  `HOS_MAIL_ON_ERROR` smallint(6) NOT NULL DEFAULT 0,
  `HOS_NOTIFY_ONCE` smallint(6) NOT NULL DEFAULT 0,
  `HOS_USER_MAIL` varchar(64) DEFAULT NULL,
  `HOS_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `HOS_NETWORK_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_NETWORK_CODE` varchar(16) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_NICKNAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `HOS_FILTER_NAME` varchar(16) DEFAULT NULL,
  `TRG_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `HOS_AUTOMATIC_LOCATION` smallint(6) DEFAULT NULL,
  `HOS_TYPE` varchar(32) DEFAULT NULL,
  `HOS_ACQUISITION_FREQUENCY` bigint(20) DEFAULT NULL,
  `HST_ID` decimal(10,0) NOT NULL,
  `HLO_ID` decimal(10,0) NOT NULL,
  `HOU_ID` decimal(10,0) NOT NULL,
  PRIMARY KEY (`HOS_NAME`),
  KEY `ECU_NAME` (`ECU_NAME`),
  KEY `TME_NAME` (`TME_NAME`),
  KEY `host_index` (`HOS_TYPE`,`HOS_ACTIVE`),
  KEY `TRG_NAME` (`TRG_NAME`),
  KEY `HST_ID` (`HST_ID`),
  KEY `HLO_ID` (`HLO_ID`),
  KEY `HOU_ID` (`HOU_ID`),
  CONSTRAINT `HOST_ibfk_1` FOREIGN KEY (`ECU_NAME`) REFERENCES `ECUSER` (`ECU_NAME`),
  CONSTRAINT `HOST_ibfk_2` FOREIGN KEY (`TME_NAME`) REFERENCES `TRANSFER_METHOD` (`TME_NAME`),
  CONSTRAINT `HOST_ibfk_3` FOREIGN KEY (`TRG_NAME`) REFERENCES `TRANSFER_GROUP` (`TRG_NAME`),
  CONSTRAINT `HOST_ibfk_4` FOREIGN KEY (`HST_ID`) REFERENCES `HOST_STATS` (`HST_ID`),
  CONSTRAINT `HOST_ibfk_5` FOREIGN KEY (`HLO_ID`) REFERENCES `HOST_LOCATION` (`HLO_ID`),
  CONSTRAINT `HOST_ibfk_6` FOREIGN KEY (`HOU_ID`) REFERENCES `HOST_OUTPUT` (`HOU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `HOST`
--

LOCK TABLES `HOST` WRITE;
/*!40000 ALTER TABLE `HOST` DISABLE KEYS */;
INSERT INTO `HOST` VALUES
(1,'admin','genericFtp','diss','diss',1,15,15000,'For access to the repository of ecpds-mover','ecpds-mover','','ectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.putTimeOut = \"PT0S\"\nftp.ignoreCheck = \"no\"\nftp.keepAlive = \"PT1M\"\nftp.listenAddress = \"${ReplicationHost[listenAddress]}\"\nftp.mkdirs = \"remote\"\nftp.passive = \"shared\"\nftp.port = \"8021\"\nftp.suffix = \".tmp\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',1,'Internet','I','REPLICATION-ECPDS-MOVER','none','internet',1,'Replication',600000,1,1,1),
(4,'admin','genericFtp','','',10,15,15000,'Backup for PDS Destinations','localhost','','ectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1728474925544\"\nectrans.putTimeOut = \"PT0S\"\nftp.passive = \"yes\"\nftp.suffix = \".tmp\"\nftp.usetmp = \"no\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',1,'Internet','I','BACKUP-REPLICATE','none','internet',1,'Backup',600000,4,4,4),
(9,'anonymous','genericSftp','your-user-id','your-password',5,15,15000,'Test host for dissemination','hostname.co.uk','/home/target/','ectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759149704347\"\nectrans.putTimeOut = \"PT0S\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',0,'Internet','I','test_dissemination','none','internet',1,'Dissemination',600000,24,24,24),
(10,'admin','genericHttp','','',1,1,0,'Test for acquisition','s3-us-west-1.amazonaws.com','$(js:function get_url_date(delayDays) {\r\n  var dt = new Date();\r\n  dt.setDate(dt.getDate() - delayDays);\r\n  return dt;\r\n}\r\n\r\nfunction padStart(string, targetLength, padString) {\r\n  targetLength = targetLength >> 0;\r\n  padString = String((typeof padString !== \'undefined\' ? padString: \' \'));\r\n  if (string.length > targetLength) {\r\n    return String(string);\r\n  } else {\r\n    targetLength = targetLength - string.length;\r\n    if (targetLength > padString.length)\r\n      padString += padString.repeat(targetLength / padString.length);\r\n    return padString.slice(0, targetLength) + String(string);\r\n  }\r\n}\r\n\r\nfunction get_url_text(fname, delayDays) {\r\n  var text0 = \"/files.airnowtech.org/airnow/\";\r\n  var today = get_url_date(delayDays);\r\n  var yyyy = today.getFullYear();\r\n  var mm = padStart(String(today.getMonth() + 1), 2, \'0\');\r\n  var dd = padStart(String(today.getDate()), 2, \'0\');\r\n  var text = \"\";\r\n  for (h = 0; h < 24; h++) {\r\n    hh = padStart(String(h), 2, \'0\');\r\n    ymd = yyyy + \"/\" + yyyy + mm + dd + fname + yyyy + mm + dd + hh + \".dat\";\r\n    text += (text0 + ymd + \"\\n\");\r\n  }\r\n  return text;\r\n}\r\n\r\nvar fname = \'/HourlyData_\';\r\nvar file_urls = \'\';\r\n\r\n// Let\'s go through the past 24 hours\r\nfor (d = 0; d < 1; d++)\r\n  file_urls += get_url_text(fname, d);\r\n\r\nreturn file_urls;)','acquisition.debug = \"yes\"\nacquisition.fileage = \"$age > (5*60*1000) && $age < (20*24*60*60*1000)\"\nacquisition.lifetime = \"PT168H\"\nacquisition.metadata = \"targetname=$destination/data/$target[11],date=$date[dateformat=yyyyMMdd]\"\nacquisition.requeueonupdate = \"yes\"\nectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759155320779\"\nectrans.putTimeOut = \"PT0S\"\nectrans.usednsname = \"yes\"\nhttp.attribute = \"href\"\nhttp.authheader = \"no\"\nhttp.credentials = \"no\"\nhttp.dodir = \"no\"\nhttp.port = \"443\"\nhttp.scheme = \"https\"\nhttp.supportedProtocols = \"TLSv1.2\"\nhttp.urldir = \"no\"\nhttp.useHead = \"yes\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',1,'Internet','I','hourly_aq_acquisition','none','internet',1,'Acquisition',600000,25,25,25),
(14,'admin','genericHttp','everyone','everyone',100,15,60000,'sbo-synop-MFR-broker','globalbroker.meteo.fr','cache/a/wis2/+/data/core/weather/surface-based-observations/synop','acquisition.dateformat = \"yyyyDDD\"\nacquisition.fileage = \"<3d\"\nacquisition.lifetime = \"PT48H\"\nacquisition.listSynchronous = \"no\"\nacquisition.maximumDuration = \"PT24H\"\nacquisition.metadata = \"targetdir=$destination/data\"\nacquisition.payloadExtension = \".json\"\nacquisition.requeueOnFailure = \"yes\"\nacquisition.requeueon = \"$time2 > $time1\"\nacquisition.target = \"$link\"\nacquisition.uniqueByTargetOnly = \"yes\"\nacquisition.useSymlink = \"yes\"\nectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT10S\"\nectrans.debug = \"yes\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759158346481\"\nectrans.listTimeOut = \"PT2H30M\"\nectrans.putTimeOut = \"PT0S\"\nectrans.usednsname = \"yes\"\nhttp.authheader = \"no\"\nhttp.credentials = \"no\"\nhttp.dodir = \"no\"\nhttp.headers = \"no\"\nhttp.listMaxThreads = \"1\"\nhttp.mqttAddPayload = \"no\"\nhttp.mqttAwait = \"PT20M\"\nhttp.mqttCleanStart = \"yes\"\nhttp.mqttKeepAliveInterval = \"PT30S\"\nhttp.mqttMaxFiles = \"2000000\"\nhttp.mqttMode = \"yes\"\nhttp.urldir = \"no\"\nhttp.useHead = \"yes\"\n###### END-OF-PROPERTIES ######\n// Extract the first canonical link, if available\nconst link = mqttPayload.links.find(l => l.rel === \'canonical\') || null;\n\n// Extract the content object, if present\nconst content = (mqttPayload.properties && mqttPayload.properties.content) || null;\n\n// Split the MQTT topic into tokens\nconst topicElems = mqttTopic.split(/[/]+/);\n\n// Get the alternative name based on data_id in properties\nconst getAlternativeName = () => {\n  const dataIdFileName = mqttPayload.properties.data_id.split(/[/]+/).pop();\n  return topicElems[topicElems.length - 1] + \".\" + topicElems[3] + \".\" + dataIdFileName;\n}\n\n// Extract the Center ID\nfunction getCenterID() {\n  return topicElems[3];\n}\n\n// Get the body, if content exists and has value and encoding\nconst getBody = () => {\n  if (content && content.value && content.encoding) {\n    return content.encoding === \'base64\'\n    ? content.value: btoa(unescape(encodeURIComponent(content.value)));\n  }\n  return null;\n}\n\n// Only allow center IDs starting with specific codes followed by a dash\nconst allowedPrefixRegex = /^((ag|ai|bi|bf|bn|bg|br|bs|bz|cg|cm|cr|cu|de|dm|dz|gd|gn|gy|hk|id|ir|ke|kn|kg|ky|jm|lc|ly|ma|ml|ms|my|mw|na|ng|rw|sa|sc|ss|sx|sz|tc|td|tg|tt|tz|vc|vg|zm|zw)-|us-noaa)/;\nconst centerID = getCenterID();\n\n// Construct the http object if link is available\nlet http;\nif (link && allowedPrefixRegex.test(centerID)) {\n  return {\n    http: {\n      mqttHref: link.href,\n      mqttBody: getBody(),\n      mqttSize: link.length,\n      mqttTime: Date.parse(mqttPayload.properties.pubtime),\n      mqttAlternativeName: getAlternativeName() + \".PT:\" + mqttPayload.properties.pubtime\n    }\n  };\n}',0,600000,'',0,0,1,'admin@ecmwf.int',1,'Internet','I','sbo-synop-MFR-broker','none','internet',1,'Acquisition',600000,29,29,29),
(15,'admin','genericHttp','everyone','everyone',32,15,15000,'Acquisition via the Global Broker CMA','gb.wis.cma.cn','cache/a/wis2/+/data/core/weather/surface-based-observations/synop','acquisition.dateformat = \"yyyyDDD\"\nacquisition.fileage = \"<3d\"\nacquisition.lifetime = \"PT48H\"\nacquisition.listSynchronous = \"no\"\nacquisition.maximumDuration = \"PT24H\"\nacquisition.metadata = \"targetdir=$destination/data\"\nacquisition.payloadExtension = \".json\"\nacquisition.requeueOnFailure = \"yes\"\nacquisition.requeueon = \"$time2 > $time1\"\nacquisition.target = \"$link\"\nacquisition.uniqueByTargetOnly = \"yes\"\nacquisition.useSymlink = \"yes\"\nectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT10S\"\nectrans.debug = \"yes\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759158348790\"\nectrans.listTimeOut = \"PT2H30M\"\nectrans.putTimeOut = \"PT0S\"\nectrans.usednsname = \"yes\"\nhttp.authheader = \"no\"\nhttp.credentials = \"no\"\nhttp.dodir = \"no\"\nhttp.headers = \"no\"\nhttp.listMaxThreads = \"1\"\nhttp.mqttAddPayload = \"no\"\nhttp.mqttAwait = \"PT20M\"\nhttp.mqttCleanStart = \"yes\"\nhttp.mqttKeepAliveInterval = \"PT30S\"\nhttp.mqttMaxFiles = \"2000000\"\nhttp.mqttMode = \"yes\"\nhttp.urldir = \"no\"\nhttp.useHead = \"yes\"\n###### END-OF-PROPERTIES ######\n// Extract the first canonical link, if available\nconst link = mqttPayload.links.find(l => l.rel === \'canonical\') || null;\n\n// Extract the content object, if present\nconst content = (mqttPayload.properties && mqttPayload.properties.content) || null;\n\n// Split the MQTT topic into tokens\nconst topicElems = mqttTopic.split(/[/]+/);\n\n// Get the alternative name based on data_id in properties\nconst getAlternativeName = () => {\n  const dataIdFileName = mqttPayload.properties.data_id.split(/[/]+/).pop();\n  return topicElems[topicElems.length - 1] + \".\" + topicElems[3] + \".\" + dataIdFileName;\n}\n\n// Extract the Center ID\nfunction getCenterID() {\n  return topicElems[3];\n}\n\n// Get the body, if content exists and has value and encoding\nconst getBody = () => {\n  if (content && content.value && content.encoding) {\n    return content.encoding === \'base64\'\n    ? content.value: btoa(unescape(encodeURIComponent(content.value)));\n  }\n  return null;\n}\n\n// Only allow center IDs starting with specific codes followed by a dash\nconst allowedPrefixRegex = /^((ag|ai|bi|bf|bn|bg|br|bs|bz|cg|cm|cr|cu|de|dm|dz|gd|gn|gy|hk|id|ir|ke|kn|kg|ky|jm|lc|ly|ma|ml|ms|my|mw|na|ng|rw|sa|sc|ss|sx|sz|tc|td|tg|tt|tz|vc|vg|zm|zw)-|us-noaa)/;\nconst centerID = getCenterID();\n\n// Construct the http object if link is available\nlet http;\nif (link && allowedPrefixRegex.test(centerID)) {\n  return {\n    http: {\n      mqttHref: link.href,\n      mqttBody: getBody(),\n      mqttSize: link.length,\n      mqttTime: Date.parse(mqttPayload.properties.pubtime),\n      mqttAlternativeName: getAlternativeName() + \".PT:\" + mqttPayload.properties.pubtime\n    }\n  };\n}',0,600000,'',0,0,1,'admin@ecmwf.int',1,'Internet','I','sbo-synop-CMA-broker','none','internet',1,'Acquisition',600000,30,30,30),
(16,'admin','genericHttp','','',1,15,15000,'Acquisition Host for Destination efas_iconeu_*','opendata.dwd.de','$(js:var root = \'/weather/nwp/icon-eu/grib\';\r\nvar steps_regex = \'(000|003|006|009|012|015|018|021|024|027|030|033|036|039|042|045|048|051|054|057|060|063|066|069|072|075|078|081|084|087|090|093|096|099|102|105|108|111|114|117|120)\';\r\nvar files_regex = \'{icon-eu_europe_regular-lat-lon_single-level_.........._\' + steps_regex + \'_.*}\';\r\nvar result = root + \'/00/t_2m/\' + files_regex + \"\\n\" +\r\nroot + \'/00/td_2m/\' + files_regex + \"\\n\" +\r\nroot + \'/00/alhfl_s/\' + files_regex + \"\\n\" +\r\nroot + \'/00/tot_prec/\' + files_regex + \"\\n\" +\r\nroot + \'/12/t_2m/\' + files_regex + \"\\n\" +\r\nroot + \'/12/td_2m/\' + files_regex + \"\\n\" +\r\nroot + \'/12/alhfl_s/\' + files_regex + \"\\n\" +\r\nroot + \'/12/tot_prec/\' + files_regex + \"\\n\";\r\nreturn result;)','acquisition.fileage = \"<10d\"\nacquisition.lifetime = \"PT168H\"\nacquisition.metadata = \"targetdir=iconeu/$date[datesource=$target[44..54],datepattern=yyyyMMddHH,dateformat=yyyyMM/dd]\"\nacquisition.requeueonsamesize = \"yes\"\nacquisition.requeueonupdate = \"yes\"\nectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759154197086\"\nectrans.putTimeOut = \"PT0S\"\nectrans.usednsname = \"yes\"\nhttp.attribute = \"href\"\nhttp.listMaxThreads = \"30\"\nhttp.listMaxWaiting = \"250\"\nhttp.maxSize = \"1MB\"\nhttp.port = \"443\"\nhttp.scheme = \"https\"\nhttp.useHead = \"yes\"\nretrieval.interruptSlow = \"yes\"\nretrieval.maximumDuration = \"PT1H40M\"\nretrieval.minimumRate = \"100B\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',1,'Internet','I','efas_iconeu_from_opendata.dwd.de','none','internet',1,'Acquisition',600000,31,31,31),
(17,'admin','genericFtp','anonymous','openecpds@ecmwf.int',3,15,15000,'Acquisition Host for Destination s2s_kwbc_enfo','ftp.cpc.ncep.noaa.gov','[dateformat=yyyyMMdd;datedelta=-0d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-1d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-2d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-3d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-4d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-5d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-6d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}\r\n[dateformat=yyyyMMdd;datedelta=-7d]/S2S/S2SRT/$date/{NCEP.CFSv2(.*)tar}','acquisition.lifetime = \"PT360H\"\nacquisition.metadata = \"targetdir=/ec/ws4/tc/emos/work/s2s/incoming/kwbc/enfo/$target[11..19],sourceDestination=$destination\"\nacquisition.requeueon = \"$time2 > $time1 || $size2 != $size1\"\nectrans.closeTimeOut = \"PT1M30S\"\nectrans.connectTimeOut = \"PT3M\"\nectrans.getTimeOut = \"PT0S\"\nectrans.lastupdate = \"1759156271799\"\nectrans.putTimeOut = \"PT0S\"\nftp.keepAlive = \"PT1M\"\nftp.passive = \"yes\"\nftp.suffix = \".tmp\"\n###### END-OF-PROPERTIES ######\n',0,600000,'',0,0,0,'',1,'Internet','I','efas_iconeu_from_opendata.dwd.de','none','internet',1,'Acquisition',600000,32,32,32),
(101,'admin','genericHttp','','',1,1,0,'Anonymous ECMWF IFS indexed 6-hour 2-metre temperature','data.ecmwf.int','$(js:var d = new Date(Date.now() - 86400000).toISOString().slice(0, 10).replace(/-/g, "");\nreturn "https://data.ecmwf.int/forecasts/" + d + "/00z/ifs/0p25/oper/" + d + "000000-6h-oper-fc.index";)','acquisition.action = "queue"\nacquisition.lifetime = "PT48H"\nacquisition.requeueonupdate = "no"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.strict = "no"\nhttp.sslValidation = "no"\nhttp.credentials = "no"\nhttp.authheader = "no"\nhttp.listMaxThreads = "1"\nhttp.gribIndexMode = "yes"\nhttp.gribIndexSelect = "{"param":"2t","levtype":"sfc","stream":"oper","type":"fc","step":"6"}"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\n###### END-OF-PROPERTIES ######\n',0,0,NULL,0,0,0,NULL,1,'Internet','I','ecmwf_indexed_to_fdb','none','internet',0,'Acquisition',600000,101,101,101),
(102,'admin','genericHttp','','',1,1,0,'Anonymous ECMWF IFS complete 0-hour GRIB2 product','data.ecmwf.int','$(js:var d = new Date(Date.now() - 86400000).toISOString().slice(0, 10).replace(/-/g, "");\nreturn "/forecasts/" + d + "/00z/ifs/0p25/oper/" + d + "000000-0h-oper-fc.grib2";)','acquisition.action = "queue"\nacquisition.lifetime = "PT48H"\nacquisition.requeueonupdate = "no"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.strict = "no"\nhttp.sslValidation = "no"\nhttp.credentials = "no"\nhttp.authheader = "no"\nhttp.dodir = "no"\nhttp.urldir = "no"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "1"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT10M"\n###### END-OF-PROPERTIES ######\n',0,0,NULL,0,0,0,NULL,1,'Internet','I','ecmwf_whole_to_fdb','none','internet',0,'Acquisition',600000,102,102,102),
(103,'admin','genericFdb','','',1,1,0,'Embedded standalone FDB archive','127.0.0.1','/','fdb.port = "19100"\nfdb.connections = "1"\nfdb.timeout = "PT2M"\nfdb.maxStagingSize = "134217728"\nectrans.sharedConnectionLimit = "yes"\n###### END-OF-PROPERTIES ######\n',0,0,NULL,0,0,0,NULL,1,'Local','L','standalone_fdb_archive','none','internet',0,'Dissemination',600000,103,103,103),
(104,'admin','genericFdb','','',1,1,0,'Retrieve each complete IFS 2-metre-temperature field into the Data Portal','127.0.0.1','$(js:var d = new Date(Date.now() - 86400000).toISOString().slice(0, 10).replace(/-/g, "");\nvar base = "class=od,expver=0001,stream=oper,date=" + d + ",time=0000,domain=g,type=fc,levtype=sfc,param=167,step=";\nreturn "[target=ifs_" + d + "_00z_2t_step0.grib2]" + base + "0\\n" + "[target=ifs_" + d + "_00z_2t_step6.grib2]" + base + "6";)','acquisition.action = "queue"\nacquisition.lifetime = "PT48H"\nacquisition.requeueonupdate = "no"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueOnFailure = "no"\nfdb.port = "19100"\nfdb.connections = "1"\nfdb.timeout = "PT30S"\nfdb.maxStagingSize = "134217728"\nfdb.maxFields = "1"\n###### END-OF-PROPERTIES ######\n',0,0,NULL,0,0,0,NULL,1,'Local','L','standalone_fdb_to_portal','none','internet',0,'Acquisition',600000,104,104,104);
/*!40000 ALTER TABLE `HOST` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `HOST_LOCATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `HOST_LOCATION` (
  `HLO_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `HLO_IP` varchar(255) CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT NULL,
  `HLO_LATITUDE` decimal(9,6) DEFAULT NULL,
  `HLO_LONGITUDE` decimal(9,6) DEFAULT NULL,
  PRIMARY KEY (`HLO_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `HOST_LOCATION`
--

LOCK TABLES `HOST_LOCATION` WRITE;
/*!40000 ALTER TABLE `HOST_LOCATION` DISABLE KEYS */;
INSERT INTO `HOST_LOCATION` VALUES
(1,NULL,NULL,NULL),
(3,NULL,NULL,NULL),
(4,NULL,NULL,NULL),
(24,NULL,NULL,NULL),
(25,NULL,NULL,NULL),
(27,NULL,NULL,NULL),
(28,NULL,NULL,NULL),
(29,NULL,NULL,NULL),
(30,NULL,NULL,NULL),
(31,NULL,NULL,NULL),
(32,NULL,NULL,NULL),
(101,NULL,NULL,NULL),
(102,NULL,NULL,NULL),
(103,NULL,NULL,NULL),
(104,NULL,NULL,NULL);
/*!40000 ALTER TABLE `HOST_LOCATION` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `HOST_OUTPUT`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `HOST_OUTPUT` (
  `HOU_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `HOU_ACQUISITION_TIME` decimal(20,0) DEFAULT NULL,
  `HOU_OUTPUT` mediumtext CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT NULL,
  PRIMARY KEY (`HOU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `HOST_OUTPUT`
--

LOCK TABLES `HOST_OUTPUT` WRITE;
/*!40000 ALTER TABLE `HOST_OUTPUT` DISABLE KEYS */;
INSERT INTO `HOST_OUTPUT` VALUES
(1,NULL,NULL),
(3,NULL,NULL),
(4,NULL,NULL),
(24,NULL,NULL),
(25,NULL,NULL),
(27,NULL,NULL),
(28,NULL,NULL),
(29,NULL,NULL),
(30,NULL,NULL),
(31,NULL,NULL),
(32,NULL,NULL),
(101,NULL,NULL),
(102,NULL,NULL),
(103,NULL,NULL),
(104,NULL,NULL);
/*!40000 ALTER TABLE `HOST_OUTPUT` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `HOST_STATS`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `HOST_STATS` (
  `HST_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `HST_CONNECTIONS` decimal(10,0) NOT NULL DEFAULT 0,
  `HST_SENT` bigint(20) NOT NULL DEFAULT 0,
  `HST_DURATION` bigint(20) NOT NULL DEFAULT 0,
  `HST_VALID` smallint(6) NOT NULL DEFAULT 0,
  `HST_CHECK_TIME` decimal(20,0) DEFAULT NULL,
  PRIMARY KEY (`HST_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `HOST_STATS`
--

LOCK TABLES `HOST_STATS` WRITE;
/*!40000 ALTER TABLE `HOST_STATS` DISABLE KEYS */;
INSERT INTO `HOST_STATS` VALUES
(1,0,0,0,0,NULL),
(3,0,0,0,0,NULL),
(4,0,0,0,0,NULL),
(24,0,0,0,0,NULL),
(25,0,0,0,0,NULL),
(27,0,0,0,0,NULL),
(28,0,0,0,0,NULL),
(29,0,0,0,0,NULL),
(30,0,0,0,0,NULL),
(31,0,0,0,0,NULL),
(32,0,0,0,0,NULL),
(101,0,0,0,0,NULL),
(102,0,0,0,0,NULL),
(103,0,0,0,0,NULL),
(104,0,0,0,0,NULL);
/*!40000 ALTER TABLE `HOST_STATS` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `HOS_ECU`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `HOS_ECU` (
  `HOS_NAME` decimal(10,0) NOT NULL DEFAULT 0,
  `ECU_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  PRIMARY KEY (`HOS_NAME`,`ECU_NAME`),
  KEY `ECU_NAME` (`ECU_NAME`),
  CONSTRAINT `HOS_ECU_ibfk_1` FOREIGN KEY (`ECU_NAME`) REFERENCES `ECUSER` (`ECU_NAME`),
  CONSTRAINT `HOS_ECU_ibfk_2` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `INCOMING_ASSOCIATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `INCOMING_ASSOCIATION` (
  `INU_ID` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`INU_ID`,`DES_NAME`),
  KEY `INU_ID` (`INU_ID`),
  KEY `INCOMING_ASSOCIATION_ibfk_2` (`DES_NAME`),
  CONSTRAINT `INCOMING_ASSOCIATION_ibfk_1` FOREIGN KEY (`INU_ID`) REFERENCES `INCOMING_USER` (`INU_ID`),
  CONSTRAINT `INCOMING_ASSOCIATION_ibfk_2` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `INCOMING_HISTORY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `INCOMING_HISTORY` (
  `INH_ID` bigint(20) NOT NULL DEFAULT 0,
  `DAT_ID` decimal(10,0) DEFAULT NULL,
  `INH_DESTINATION` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `INH_FILE_NAME` varchar(256) DEFAULT NULL,
  `INH_FILE_SIZE` bigint(20) NOT NULL DEFAULT 0,
  `INH_META_STREAM` varchar(32) DEFAULT NULL,
  `INH_META_TIME` varchar(16) DEFAULT NULL,
  `INH_META_TYPE` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `INH_PRIORITY` decimal(10,0) NOT NULL DEFAULT 0,
  `INH_START_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `INH_SCHEDULED_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `INH_TIME_BASE` decimal(20,0) NOT NULL DEFAULT 0,
  `INH_TIME_STEP` bigint(20) NOT NULL DEFAULT 0,
  `INH_DURATION` bigint(20) DEFAULT NULL,
  `INH_SENT` bigint(20) DEFAULT NULL,
  `INH_PROTOCOL` varchar(16) DEFAULT NULL,
  `INH_TRANSFER_SERVER` varchar(128) DEFAULT NULL,
  `INH_HOST_ADDRESS` varchar(255) DEFAULT NULL,
  `INH_USER_NAME` varchar(32) DEFAULT NULL,
  `INH_UPLOAD` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`INH_ID`),
  KEY `DAT_ID` (`DAT_ID`),
  KEY `INCOMING_HISTORY_INH_SCHEDULED_TIME_IDX` (`INH_SCHEDULED_TIME`),
  KEY `INH_START_TIME_IDX` (`INH_START_TIME`),
  CONSTRAINT `INCOMING_HISTORY_ibfk_1` FOREIGN KEY (`DAT_ID`) REFERENCES `DATA_TRANSFER` (`DAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `INCOMING_PERMISSION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `INCOMING_PERMISSION` (
  `INU_ID` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `OPE_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`INU_ID`,`OPE_NAME`),
  KEY `OPE_NAME` (`OPE_NAME`),
  CONSTRAINT `INCOMING_PERMISSION_ibfk_1` FOREIGN KEY (`INU_ID`) REFERENCES `INCOMING_USER` (`INU_ID`),
  CONSTRAINT `INCOMING_PERMISSION_ibfk_2` FOREIGN KEY (`OPE_NAME`) REFERENCES `OPERATION` (`OPE_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `INCOMING_PERMISSION`
--

LOCK TABLES `INCOMING_PERMISSION` WRITE;
/*!40000 ALTER TABLE `INCOMING_PERMISSION` DISABLE KEYS */;
INSERT INTO `INCOMING_PERMISSION` VALUES
('test','delete'),
('test','dir'),
('test','get'),
('test','mkdir'),
('test','mtime'),
('test','put'),
('test','rename'),
('test','rmdir'),
('test','size');
/*!40000 ALTER TABLE `INCOMING_PERMISSION` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `INCOMING_POLICY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `INCOMING_POLICY` (
  `INP_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `INP_COMMENT` varchar(512) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `INP_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `INP_DATA` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`INP_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `INCOMING_POLICY`
--

LOCK TABLES `INCOMING_POLICY` WRITE;
/*!40000 ALTER TABLE `INCOMING_POLICY` DISABLE KEYS */;
INSERT INTO `INCOMING_POLICY` VALUES
('test_destinations','Example of a data policy for the test user',1,'');
/*!40000 ALTER TABLE `INCOMING_POLICY` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `INCOMING_USER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `INCOMING_USER` (
  `INU_ID` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `INU_PASSWORD` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `INU_COMMENT` varchar(512) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `INU_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `INU_LAST_LOGIN` decimal(20,0) DEFAULT NULL,
  `INU_LAST_LOGIN_HOST` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `COU_ISO` char(2) DEFAULT NULL,
  `INU_DATA` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `INU_SYNCHRONIZED` smallint(6) NOT NULL DEFAULT 0,
  `INU_AUTHORIZED_KEYS` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `INU_PORTAL_SERVICE` varchar(16) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT 'standard-login',
  `INU_PASSWORD_HASH` varchar(255) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `INU_S3_SECRET` varchar(768) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  PRIMARY KEY (`INU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `PORTAL_SUBSCRIBER`
--

CREATE TABLE `PORTAL_SUBSCRIBER` (
  `PSB_ID`           bigint(20) NOT NULL AUTO_INCREMENT,
  `PSB_INU_ID`       varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `PSB_EMAIL`        varchar(512) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `PSB_NAME`         varchar(256) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `PSB_ISO`          char(2) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `PSB_PASSWORD`     varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `PSB_ACTIVE`       smallint(6) NOT NULL DEFAULT 0,
  `PSB_VERIFY_TOKEN` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `PSB_CREATED_TIME` decimal(20,0) DEFAULT NULL,
  PRIMARY KEY (`PSB_ID`),
  UNIQUE KEY `PSB_EMAIL_INU_ID` (`PSB_EMAIL`, `PSB_INU_ID`),
  KEY `PSB_INU_ID` (`PSB_INU_ID`),
  KEY `PSB_VERIFY_TOKEN` (`PSB_VERIFY_TOKEN`),
  CONSTRAINT `PORTAL_SUBSCRIBER_ibfk_1` FOREIGN KEY (`PSB_INU_ID`) REFERENCES `INCOMING_USER` (`INU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_bin;

--
-- Dumping data for table `INCOMING_USER`
--

LOCK TABLES `INCOMING_USER` WRITE;
/*!40000 ALTER TABLE `INCOMING_USER` DISABLE KEYS */;
INSERT INTO `INCOMING_USER` (`INU_ID`,`INU_PASSWORD`,`INU_COMMENT`,`INU_ACTIVE`,`INU_LAST_LOGIN`,`INU_LAST_LOGIN_HOST`,`COU_ISO`,`INU_DATA`,`INU_SYNCHRONIZED`,`INU_AUTHORIZED_KEYS`,`INU_PORTAL_SERVICE`) VALUES
('test','test2021','For accessing the test destinations',1,1759148604470,'Using sftp on DataMover=ecpds-mover from test@127.0.0.1','ew','portal.domain = \"data\"\r\nportal.color = \"dodgerblue\"\r\nportal.headerRegistry = \"\r\n(== {.*.grib2?$}) Content-Type=application/grib\r\n(== {.*.index$}) Content-Type=application/json\r\n\"\r\nportal.maxConnections = \"100\"\r\nportal.mqttPermission = \"#\"\r\nportal.order = \"asc\"\r\nportal.recordHistory = \"yes\"\r\nportal.recordSplunk = \"yes\"\r\nportal.simpleList = \"no\"\r\nportal.sort = \"target\"\r\nportal.triggerEvent = \"yes\"\r\nportal.triggerLastRangeOnly = \"yes\"\r\nportal.updateLastLoginInformation = \"no\"\r\nportal.welcome = \"\r\n***********************************************\r\nPDS Data Portal\r\n\r\nPlease note you can also access the Data Portal\r\nwith the same credentials through https/sftp.\r\n***********************************************\r\n\"',0,'','standard-login');
/*!40000 ALTER TABLE `INCOMING_USER` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `METADATA_ATTRIBUTE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `METADATA_ATTRIBUTE` (
  `MEA_NAME` varchar(26) NOT NULL DEFAULT '',
  PRIMARY KEY (`MEA_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `METADATA_VALUE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `METADATA_VALUE` (
  `MEV_ID` bigint(20) NOT NULL DEFAULT 0,
  `DAF_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `MEA_NAME` varchar(26) DEFAULT NULL,
  `MEV_VALUE` varchar(256) DEFAULT NULL,
  PRIMARY KEY (`MEV_ID`),
  KEY `DAF_ID` (`DAF_ID`),
  KEY `MEA_NAME` (`MEA_NAME`),
  KEY `MEV_VALUE_IDX` (`MEA_NAME`,`MEV_VALUE`),
  CONSTRAINT `METADATA_VALUE_ibfk_1` FOREIGN KEY (`DAF_ID`) REFERENCES `DATA_FILE` (`DAF_ID`),
  CONSTRAINT `METADATA_VALUE_ibfk_2` FOREIGN KEY (`MEA_NAME`) REFERENCES `METADATA_ATTRIBUTE` (`MEA_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `MONITORING_VALUE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `MONITORING_VALUE` (
  `MOV_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `MOV_EARLIEST_TIME` decimal(20,0) DEFAULT NULL,
  `MOV_LATEST_TIME` decimal(20,0) DEFAULT NULL,
  `MOV_PREDICTED_TIME` decimal(20,0) DEFAULT NULL,
  `MOV_TARGET_TIME` decimal(20,0) DEFAULT NULL,
  PRIMARY KEY (`MOV_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `OPERATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `OPERATION` (
  `OPE_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `OPE_VALIDITY` decimal(10,0) NOT NULL,
  `OPE_COMMENT` varchar(1024) DEFAULT NULL,
  PRIMARY KEY (`OPE_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `OPERATION`
--

LOCK TABLES `OPERATION` WRITE;
/*!40000 ALTER TABLE `OPERATION` DISABLE KEYS */;
INSERT INTO `OPERATION` VALUES
('delete',-1,'Delete files'),
('dir',-1,'List files'),
('get',-1,'Download files'),
('mkdir',-1,'Make directory'),
('mtime',-1,'Modification time'),
('put',-1,'Upload files'),
('rename',-1,'Rename files'),
('rmdir',-1,'Remove directory'),
('size',-1,'Size files');
/*!40000 ALTER TABLE `OPERATION` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `POLICY_ASSOCIATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `POLICY_ASSOCIATION` (
  `INP_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`INP_ID`,`DES_NAME`),
  KEY `INP_ID` (`INP_ID`),
  KEY `POLICY_ASSOCIATION_ibfk_2` (`DES_NAME`),
  CONSTRAINT `POLICY_ASSOCIATION_ibfk_1` FOREIGN KEY (`INP_ID`) REFERENCES `INCOMING_POLICY` (`INP_ID`),
  CONSTRAINT `POLICY_ASSOCIATION_ibfk_2` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `POLICY_ASSOCIATION`
--

LOCK TABLES `POLICY_ASSOCIATION` WRITE;
/*!40000 ALTER TABLE `POLICY_ASSOCIATION` DISABLE KEYS */;
INSERT INTO `POLICY_ASSOCIATION` VALUES
('test_destinations','aviso_demo'),
('test_destinations','efas_iconeu_opendata'),
('test_destinations','hourly_aq'),
('test_destinations','mqtt_demo'),
('test_destinations','wis2_sbo'),
('test_destinations','ecmwf_indexed_to_fdb'),
('test_destinations','ecmwf_whole_to_fdb'),
('test_destinations','fdb_to_portal');
/*!40000 ALTER TABLE `POLICY_ASSOCIATION` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `POLICY_USER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `POLICY_USER` (
  `INP_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `INU_ID` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`INP_ID`,`INU_ID`),
  KEY `INP_ID` (`INP_ID`),
  KEY `POLICY_USER_ibfk_2` (`INU_ID`),
  CONSTRAINT `POLICY_USER_ibfk_1` FOREIGN KEY (`INP_ID`) REFERENCES `INCOMING_POLICY` (`INP_ID`),
  CONSTRAINT `POLICY_USER_ibfk_2` FOREIGN KEY (`INU_ID`) REFERENCES `INCOMING_USER` (`INU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `POLICY_USER`
--

LOCK TABLES `POLICY_USER` WRITE;
/*!40000 ALTER TABLE `POLICY_USER` DISABLE KEYS */;
INSERT INTO `POLICY_USER` VALUES
('test_destinations','test');
/*!40000 ALTER TABLE `POLICY_USER` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `PRODUCT_METADATA`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `PRODUCT_METADATA` (
  `PRM_PRODUCT` varchar(64) NOT NULL,
  `PRM_TYPE` varchar(32) NOT NULL DEFAULT '',
  `PRM_DESCRIPTION` text DEFAULT NULL,
  `PRM_TIPS` text DEFAULT NULL,
  `PRM_GROUP_TIMES` tinyint(1) NOT NULL DEFAULT 0,
  `PRM_DELAY_NOTIFICATION` tinyint(1) NOT NULL DEFAULT 1,
  `PRM_UPDATED_AT` datetime DEFAULT NULL,
  PRIMARY KEY (`PRM_PRODUCT`,`PRM_TYPE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `DELAY_NOTICE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `DELAY_NOTICE` (
  `DLN_REF` varchar(16) NOT NULL,
  `DLN_STATUS` varchar(16) NOT NULL,
  `DLN_CREATED_AT` datetime NOT NULL,
  `DLN_CREATED_BY` varchar(64) NOT NULL DEFAULT '',
  `DLN_UPDATED_AT` datetime NOT NULL,
  `DLN_VERSION` int(11) NOT NULL DEFAULT 1,
  `DLN_CONTENT` mediumtext NOT NULL,
  PRIMARY KEY (`DLN_REF`),
  KEY `DLN_CREATED_AT_IDX` (`DLN_CREATED_AT`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `OPERATIONAL_EVENT`
--
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `OPERATIONAL_EVENT` (
  `OEV_SEQUENCE` bigint NOT NULL AUTO_INCREMENT,
  `OEV_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `OEV_OWNER` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `OEV_CREATED_AT` timestamp(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `OEV_PAYLOAD` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PRIMARY KEY (`OEV_SEQUENCE`),
  UNIQUE KEY `OEV_ID_IDX` (`OEV_ID`),
  KEY `OEV_OWNER_SEQUENCE_IDX` (`OEV_OWNER`, `OEV_SEQUENCE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `NOTIFICATION_HISTORY_STATE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_HISTORY_STATE` (
  `NHS_ID` tinyint NOT NULL,
  `NHS_NEXT_SEQUENCE` bigint NOT NULL,
  `NHS_PAYLOAD_BYTES` bigint NOT NULL,
  `NHS_LAST_TIME` bigint NOT NULL,
  PRIMARY KEY (`NHS_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `NOTIFICATION_HISTORY_STATE`
--

LOCK TABLES `NOTIFICATION_HISTORY_STATE` WRITE;
/*!40000 ALTER TABLE `NOTIFICATION_HISTORY_STATE` DISABLE KEYS */;
INSERT INTO `NOTIFICATION_HISTORY_STATE` VALUES (1, 0, 0, 0);
/*!40000 ALTER TABLE `NOTIFICATION_HISTORY_STATE` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `NOTIFICATION_HISTORY_STREAM`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_HISTORY_STREAM` (
  `DES_NAME` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NHS_NEXT_SEQUENCE` bigint NOT NULL,
  `NHS_REMOVED_SEQUENCE` bigint NOT NULL,
  `NHS_REMOVED_EVENT_SEQUENCE` bigint NOT NULL DEFAULT 0,
  `NHS_REMOVED_EVENT_TIME` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`DES_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `NOTIFICATION_HISTORY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_HISTORY` (
  `NH_SEQUENCE` bigint NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NH_STREAM_SEQUENCE` bigint NOT NULL,
  `NH_STORED_AT` bigint NOT NULL,
  `NH_PAYLOAD_BYTES` int NOT NULL,
  `NH_TARGET` varchar(256) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NH_EVENT_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `NH_PAYLOAD` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PRIMARY KEY (`NH_SEQUENCE`),
  UNIQUE KEY `NH_STREAM` (`DES_NAME`, `NH_STREAM_SEQUENCE`),
  UNIQUE KEY `NH_EVENT_ID_UNIQUE` (`NH_EVENT_ID`),
  KEY `NH_EXPIRY` (`DES_NAME`, `NH_STORED_AT`, `NH_STREAM_SEQUENCE`),
  KEY `NH_AVISO` (`DES_NAME`, `NH_SEQUENCE`),
  KEY `NH_AVISO_DATE` (`DES_NAME`, `NH_STORED_AT`, `NH_SEQUENCE`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `ACQUISITION_CHECKPOINT`
--

CREATE TABLE `ACQUISITION_CHECKPOINT` (
  `ACP_KEY` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `ACP_SEQUENCE` bigint NOT NULL,
  `ACP_INVENTORY_AT` bigint NOT NULL,
  PRIMARY KEY (`ACP_KEY`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

--
-- Table structure for table `HOST_PASSWORD_ROTATION`
--

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_SECRET` (
  `HPS_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPS_CIPHERTEXT` text CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `HPS_DESTROYED` boolean NOT NULL DEFAULT 0,
  PRIMARY KEY (`HPS_REF`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_ROTATION` (
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPR_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPR_RETIRE_GRACE_SECONDS` int unsigned NOT NULL DEFAULT 86400,
  `HPR_STATE` enum('STAGING','STAGED','TESTED','DISCARDING') NOT NULL,
  `HPR_CREATED_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  `HPR_TEST_ENDPOINT` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `HPR_TESTED_AT` timestamp(6) NULL DEFAULT NULL,
  `HPR_TEST_HOST` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  PRIMARY KEY (`HOS_NAME`),
  UNIQUE KEY `HPR_REF_UNIQUE` (`HPR_REF`),
  CONSTRAINT `HPR_HOST_FK` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_PROBE_ATTEMPT` (
  `HPP_ID` bigint unsigned NOT NULL AUTO_INCREMENT,
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPP_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  PRIMARY KEY (`HPP_ID`),
  KEY `HPP_HOST_TIME` (`HOS_NAME`,`HPP_AT`),
  CONSTRAINT `HPP_HOST_FK` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_ACTIVATION` (
  `HPA_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPA_RETIRE_GRACE_SECONDS` int unsigned NOT NULL DEFAULT 86400,
  `HPA_FIRST_SUCCESS_AT` timestamp(6) NULL DEFAULT NULL,
  `HOS_NAME` decimal(10,0) NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `HPA_ENDPOINT` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPA_HOST_CONFIG` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPA_APPROVAL_REV` char(36) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `HPA_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  PRIMARY KEY (`HPA_REF`),
  KEY `HPA_HOST_TIME` (`HOS_NAME`,`HPA_AT`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_ACTIVE` (
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPA_ACTIVE_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPA_PREVIOUS_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  PRIMARY KEY (`HOS_NAME`),
  CONSTRAINT `HPA_HOST_FK` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`) ON DELETE RESTRICT,
  CONSTRAINT `HPA_ACTIVE_FK` FOREIGN KEY (`HPA_ACTIVE_REF`) REFERENCES `HOST_PASSWORD_ACTIVATION` (`HPA_REF`),
  CONSTRAINT `HPA_PREVIOUS_FK` FOREIGN KEY (`HPA_PREVIOUS_REF`) REFERENCES `HOST_PASSWORD_ACTIVATION` (`HPA_REF`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_APPROVAL` (
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HAP_REV` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `HAP_ADDRESS` varchar(253) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_PORT` smallint unsigned NOT NULL,
  `HAP_LOGIN` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_MODULE` varchar(255) NOT NULL,
  `HAP_ARCHIVE` text NOT NULL,
  `HAP_HOST_CONFIG` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_FINGERPRINT` char(50) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_DIRECTORY` varchar(1024) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_CREATED_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  PRIMARY KEY (`HOS_NAME`,`HAP_REV`),
  CONSTRAINT `HAP_HOST_FK` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_APPROVAL_CURRENT` (
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HAP_REV` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (`HOS_NAME`),
  CONSTRAINT `HAC_REV_FK` FOREIGN KEY (`HOS_NAME`,`HAP_REV`)
    REFERENCES `HOST_PASSWORD_APPROVAL` (`HOS_NAME`,`HAP_REV`) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_APPROVAL_PROBE` (
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPR_REF` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HAP_REV` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PRIMARY KEY (`HOS_NAME`,`HPR_REF`),
  CONSTRAINT `HAB_REV_FK` FOREIGN KEY (`HOS_NAME`,`HAP_REV`)
    REFERENCES `HOST_PASSWORD_APPROVAL` (`HOS_NAME`,`HAP_REV`) ON DELETE RESTRICT
) ENGINE=InnoDB;

--
-- Table structure for table `NOTIFICATION_CHECKPOINT`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_CHECKPOINT` (
  `INU_ID` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `DES_NAME` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NCP_VALUES` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NCP_OLDEST_UPDATED` bigint DEFAULT NULL,
  PRIMARY KEY (`INU_ID`, `DES_NAME`),
  KEY `NCP_EXPIRY` (`NCP_OLDEST_UPDATED`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `NOTIFICATION_OUTBOX_STATE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_OUTBOX_STATE` (
  `NOS_ID` tinyint NOT NULL,
  `NOS_PAYLOAD_BYTES` bigint NOT NULL,
  `NOS_VERSION` bigint NOT NULL,
  PRIMARY KEY (`NOS_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `NOTIFICATION_OUTBOX_STATE`
--

LOCK TABLES `NOTIFICATION_OUTBOX_STATE` WRITE;
/*!40000 ALTER TABLE `NOTIFICATION_OUTBOX_STATE` DISABLE KEYS */;
INSERT INTO `NOTIFICATION_OUTBOX_STATE` VALUES (1, 0, 0);
/*!40000 ALTER TABLE `NOTIFICATION_OUTBOX_STATE` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `NOTIFICATION_OUTBOX`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_OUTBOX` (
  `NOB_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `NOB_TOPIC` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NOB_PAYLOAD` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NOB_PAYLOAD_BYTES` int NOT NULL,
  PRIMARY KEY (`NOB_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `NOTIFICATION_OUTBOX_TARGET`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `NOTIFICATION_OUTBOX_TARGET` (
  `NOB_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `TRS_NAME` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `NOT_NEXT_ATTEMPT` bigint NOT NULL,
  `NOT_ATTEMPTS` int NOT NULL,
  `NOT_LEASE_UNTIL` bigint NOT NULL,
  `NOT_LEASE_TOKEN` char(36) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  PRIMARY KEY (`NOB_ID`, `TRS_NAME`),
  KEY `NOT_DUE` (`NOT_NEXT_ATTEMPT`, `NOT_LEASE_UNTIL`),
  CONSTRAINT `NOT_OUTBOX_FK` FOREIGN KEY (`NOB_ID`) REFERENCES `NOTIFICATION_OUTBOX` (`NOB_ID`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `STORAGE_POLICY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `STORAGE_POLICY` (
  `SPO_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `SPO_COMMENT` text DEFAULT NULL,
  `SPO_ACTIVE` smallint(6) NOT NULL DEFAULT 1,
  `SPO_MODE` varchar(16) NOT NULL DEFAULT 'DRY_RUN',
  `SPO_ORDER` int(11) NOT NULL DEFAULT 0,
  `SPO_DESTINATIONS` varchar(1024) DEFAULT NULL,
  `SPO_DESTINATION_TYPES` varchar(256) DEFAULT NULL,
  `SPO_TRANSFER_GROUPS` varchar(256) DEFAULT NULL,
  `SPO_FILE_PATTERN` varchar(512) DEFAULT NULL,
  `SPO_REQUEUE_WINDOW_MS` bigint(20) NOT NULL DEFAULT 604800000,
  `SPO_RESTART_ON_REQUEUE` smallint(6) NOT NULL DEFAULT 0,
  `SPO_DROP_REPLICAS` smallint(6) NOT NULL DEFAULT 0,
  `SPO_DROP_REPLICAS_AFTER_MS` bigint(20) NOT NULL DEFAULT 3600000,
  `SPO_MIN_RETENTION_MS` bigint(20) NOT NULL DEFAULT 0,
  `SPO_GRACE_MS` bigint(20) NOT NULL DEFAULT 0,
  `SPO_LAZY_REPLICATION_MS` bigint(20) NOT NULL DEFAULT 0,
  `SPO_HIGH_WATERMARK` int(11) NOT NULL DEFAULT 0,
  `SPO_LOW_WATERMARK` int(11) NOT NULL DEFAULT 0,
  `SPO_UPDATED_AT` datetime NOT NULL,
  `SPO_UPDATED_BY` varchar(64) NOT NULL DEFAULT '',
  PRIMARY KEY (`SPO_NAME`),
  KEY `SPO_ORDER_IDX` (`SPO_ORDER`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `STORAGE_LIFECYCLE`
--

CREATE TABLE STORAGE_LIFECYCLE (
  DAF_ID decimal(10,0) NOT NULL,
  SLC_INSTANCE int NOT NULL DEFAULT 0,
  SLC_PIN_UNTIL bigint NOT NULL DEFAULT 0,
  SLC_PIN_REASON varchar(512) NOT NULL DEFAULT '',
  SLC_PIN_BY varchar(64) NOT NULL DEFAULT '',
  SLC_STATE varchar(32) NOT NULL DEFAULT 'FULL',
  SLC_MESSAGE varchar(1024) NOT NULL DEFAULT '',
  SLC_POLICIES varchar(2048) NOT NULL DEFAULT '',
  SLC_ELIGIBLE_AT bigint NOT NULL DEFAULT 0,
  SLC_GUARANTEED_UNTIL bigint NOT NULL DEFAULT 0,
  SLC_EVALUATED_AT bigint NOT NULL DEFAULT 0,
  SLC_REDUCED_AT bigint NOT NULL DEFAULT 0,
  SLC_RECLAIMABLE_BYTES bigint NOT NULL DEFAULT 0,
  SLC_RECLAIMED_BYTES bigint NOT NULL DEFAULT 0,
  SLC_REPLICAS_DROPPED bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (DAF_ID),
  CONSTRAINT STORAGE_LIFECYCLE_FILE_FK FOREIGN KEY (DAF_ID) REFERENCES DATA_FILE (DAF_ID) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE STORAGE_POLICY_METRIC (
  SPO_NAME varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  SPM_RECLAIMED_BYTES bigint NOT NULL DEFAULT 0,
  SPM_REPLICAS_DROPPED bigint NOT NULL DEFAULT 0,
  SPM_LAST_APPLIED bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (SPO_NAME)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

--
-- Table structure for table `SYSTEM_MESSAGE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `SYSTEM_MESSAGE` (
  `SYM_ID` bigint(20) NOT NULL AUTO_INCREMENT,
  `SYM_MESSAGE` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `SYM_MARKDOWN` tinyint(1) NOT NULL DEFAULT 0,
  `SYM_LEVEL` varchar(16) NOT NULL DEFAULT 'warning',
  `SYM_START_TIME` decimal(20,0) NOT NULL,
  `SYM_END_TIME` decimal(20,0) NOT NULL,
  `SYM_CREATED_BY` varchar(128) DEFAULT NULL,
  `SYM_CREATED_AT` decimal(20,0) NOT NULL,
  PRIMARY KEY (`SYM_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `PRODUCT_STATUS`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `PRODUCT_STATUS` (
  `PRS_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `STA_CODE` varchar(4) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `PRS_STREAM` varchar(255) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `PRS_STEP` bigint(20) NOT NULL DEFAULT 0,
  `PRS_TIME` varchar(16) NOT NULL DEFAULT '',
  `PRS_SCHEDULE_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `PRS_LAST_UPDATE` decimal(20,0) NOT NULL DEFAULT 0,
  `PRS_TIME_BASE` decimal(20,0) DEFAULT NULL,
  `PRS_COMMENT` varchar(255) DEFAULT NULL,
  `PRS_USER_STATUS` varchar(32) DEFAULT NULL,
  `PRS_TYPE` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `PRS_BUFFER` bigint(20) DEFAULT 0,
  PRIMARY KEY (`PRS_ID`),
  KEY `STA_CODE` (`STA_CODE`),
  KEY `productStatusSchedule` (`PRS_SCHEDULE_TIME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `PUBLICATION`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `PUBLICATION` (
  `PUB_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `PUB_SCHEDULED_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `DAT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `PUB_OPTIONS` varchar(1024) DEFAULT NULL,
  `PUB_DONE` smallint(6) NOT NULL DEFAULT 0,
  `PUB_PROCESSED_TIME` decimal(20,0) DEFAULT NULL,
  PRIMARY KEY (`PUB_ID`),
  KEY `DAT_ID` (`DAT_ID`),
  CONSTRAINT `PUBLICATION_ibfk_1` FOREIGN KEY (`DAT_ID`) REFERENCES `DATA_TRANSFER` (`DAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `MQTT_ACTIVITY`
--
CREATE TABLE `MQTT_ACTIVITY` (
  `MQA_OWNER` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  `MQA_ID` bigint NOT NULL,
  `MQA_UPDATED_AT` bigint NOT NULL,
  `MQA_EXPIRES_AT` bigint NOT NULL,
  `MQA_PAYLOAD` mediumtext CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PRIMARY KEY (`MQA_OWNER`, `MQA_ID`),
  KEY `MQA_OWNER_UPDATED_IDX` (`MQA_OWNER`, `MQA_UPDATED_AT`, `MQA_ID`),
  KEY `MQA_EXPIRES_IDX` (`MQA_EXPIRES_AT`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

--
-- Table structure for table `SYSTEM_PHYSICAL_LOCATION`
--

CREATE TABLE `SYSTEM_PHYSICAL_LOCATION` (
  `SPL_MACHINE_ID` varchar(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `SPL_TARGET_KEY` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `SPL_LOCATION` varchar(1024) DEFAULT NULL,
  `SPL_STATUS` varchar(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `SPL_LAST_SUCCESS` bigint(20) NOT NULL DEFAULT 0,
  `SPL_LAST_ATTEMPT` bigint(20) NOT NULL,
  PRIMARY KEY (`SPL_MACHINE_ID`),
  CONSTRAINT `SPL_STATUS_VALID` CHECK (`SPL_STATUS` IN ('SUCCESS','NOT_CONFIGURED','UNSUPPORTED','TIMEOUT','ERROR')),
  CONSTRAINT `SPL_TIME_VALID` CHECK (`SPL_LAST_SUCCESS` >= 0 AND `SPL_LAST_ATTEMPT` > 0 AND `SPL_LAST_SUCCESS` <= `SPL_LAST_ATTEMPT`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

--
-- Table structure for table `SYS_CONFIG`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `SYS_CONFIG` (
  `SCF_GROUP` varchar(64) NOT NULL,
  `SCF_PARAM_NAME` varchar(128) NOT NULL,
  `SCF_PARAM_VALUE` mediumtext DEFAULT NULL,
  `SCF_UPDATED_AT` datetime DEFAULT NULL,
  PRIMARY KEY (`SCF_GROUP`,`SCF_PARAM_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Default public login content (editable from Administration -> Login Page Content).
-- Article paths resolve under https://ecmwf.github.io/open-ecpds/.
--

INSERT INTO `SYS_CONFIG` (`SCF_GROUP`, `SCF_PARAM_NAME`, `SCF_PARAM_VALUE`, `SCF_UPDATED_AT`) VALUES
('LoginPageContent', 'configuration', '{
  "enabled": true,
  "messages": [
    {"text":"Your data. Your protocol. Your choice.","article":"concepts/protocols/","label":"Explore supported protocols","audience":"both","enabled":true},
    {"text":"Built at ECMWF. Built for data across domains.","article":"why-openecpds/","label":"Why OpenECPDS?","audience":"both","enabled":true},
    {"text":"Acquire, distribute and share from one platform.","article":"use-cases/acquisition/","label":"Discover automated acquisition","audience":"both","enabled":true},
    {"text":"Many protocols. One welcoming Data Portal.","article":"use-cases/data-portal/","label":"Explore self-service data access","audience":"both","enabled":true},
    {"text":"Open source. No proprietary platform lock-in.","article":"concepts/plugin-infrastructure/","label":"Explore extensions and integrations","audience":"both","enabled":true},
    {"text":"Connect on-premises systems and cloud storage.","article":"transfer-modules/","label":"Find your transfer module","audience":"both","enabled":true},
    {"text":"Bring data closer to the people who need it.","article":"architecture/continental-data-movers/","label":"Discover distributed Data Movers","audience":"both","enabled":true},
    {"text":"See where your data is moving.","article":"monitor-ui/monitoring/","label":"Explore monitoring and Live Earth","audience":"both","enabled":true},
    {"text":"Turn transfer activity into actionable insight.","article":"event-logging/overview/","label":"Discover logs, traces and metrics","audience":"both","enabled":true},
    {"text":"Publish once. Notify your data consumers.","article":"notifications/mqtt-overview/","label":"Explore MQTT notifications","audience":"both","enabled":true},
    {"text":"Make room for new data, with retention safeguards.","article":"administration/storage-lifecycle-policies/","label":"Explore optional storage lifecycle policies","audience":"both","enabled":true},
    {"text":"Start small. Build your own data exchange.","article":"getting-started/standalone/","label":"Try the standalone container","audience":"both","enabled":true}
  ]
}', NOW());

--
-- Default Product Status Messages
--

INSERT INTO `SYS_CONFIG` (`SCF_GROUP`, `SCF_PARAM_NAME`, `SCF_PARAM_VALUE`, `SCF_UPDATED_AT`) VALUES
('ProductStatus', 'productDelayMessage', 'Dear colleagues,

The dissemination of ECMWF {{PRODUCT}} products for the {{CYCLE}}Z cycle is delayed.

**Product descriptions:**

{{DESCRIPTION}}

Our teams and partners are actively working to restore services.

We will provide an update as soon as further information is available.

For the latest information, please refer to the ECMWF service status page:
<https://www.ecmwf.int/en/service-status>

We apologise for the inconvenience.

Kind regards,

**ECMWF Duty Manager**', NULL),
('ProductStatus', 'productResumedMessage', 'Dear colleagues,

The issues affecting the {{PRODUCT}} {{CYCLE}}Z cycle have been resolved and dissemination has resumed.

**Product descriptions:**

{{DESCRIPTION}}

We apologise for the inconvenience caused by the delay.

Kind regards,

**ECMWF Duty Manager**', NULL),
('ProductStatus', 'productDelayMessageGrouped', 'Dear colleagues,

The dissemination of ECMWF {{PRODUCTS}} products for the {{CYCLES}}Z cycles is delayed.

**Product descriptions:**

{{DESCRIPTION}}

- **Reason:** {{REASON}}
- **Expected delay:** {{EXPECTED_DELAY}}
- **Estimated time of availability:** {{ETA}}

{{AFFECTED}}

Our teams and partners are actively working to restore services.

{{NOTE}}

We will provide an update as soon as further information is available.

For the latest information, please refer to the ECMWF service status page:
<https://www.ecmwf.int/en/service-status>

We apologise for the inconvenience caused by this delay.

Kind regards,

**ECMWF Duty Manager**', NULL),
('ProductStatus', 'productResumedMessageGrouped', 'Dear colleagues,

The issues affecting the {{PRODUCTS}} {{CYCLES}}Z cycles have been resolved and dissemination has resumed.

**Product descriptions:**

{{DESCRIPTION}}

- **Original reason:** {{REASON}}
- **Expected delay:** {{EXPECTED_DELAY}}
- **Previous estimated time of availability:** {{ETA}}

{{NOTE}}

We apologise for the inconvenience caused by the delay.

Kind regards,

**ECMWF Duty Manager**', NULL);

--
-- Table structure for table `SCHEDULER_VALUE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `SCHEDULER_VALUE` (
  `SCV_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `HOS_NAME` decimal(10,0) DEFAULT NULL,
  `SCV_START_COUNT` decimal(10,0) NOT NULL DEFAULT 0,
  `SCV_RESET_TIME` decimal(20,0) DEFAULT NULL,
  `SCV_LAST_TRANSFER_OK` decimal(10,0) DEFAULT NULL,
  `SCV_LAST_TRANSFER_KO` decimal(10,0) DEFAULT NULL,
  `SCV_HAS_REQUEUED` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`SCV_ID`),
  KEY `HOS_NAME` (`HOS_NAME`),
  CONSTRAINT `SCHEDULER_VALUE_ibfk_1` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `SCHEDULER_VALUE`
--

LOCK TABLES `SCHEDULER_VALUE` WRITE;
/*!40000 ALTER TABLE `SCHEDULER_VALUE` DISABLE KEYS */;
INSERT INTO `SCHEDULER_VALUE` VALUES
(9,NULL,0,NULL,NULL,NULL,0),
(11,NULL,0,NULL,NULL,NULL,0),
(12,NULL,0,NULL,NULL,NULL,0),
(13,NULL,0,NULL,204,NULL,0),
(14,NULL,0,NULL,NULL,NULL,0),
(15,NULL,0,NULL,NULL,NULL,0);
/*!40000 ALTER TABLE `SCHEDULER_VALUE` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `TRANSFER_GROUP`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `TRANSFER_GROUP` (
  `TRG_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TRG_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `TRG_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `TRG_MIN_FILTERING_COUNT` decimal(10,0) DEFAULT 0,
  `TRG_MIN_REPLICATION_COUNT` decimal(10,0) DEFAULT 0,
  `TRG_REPLICATE` smallint(6) DEFAULT 0,
  `TRG_FILTER` smallint(6) DEFAULT 0,
  `HOS_NAME_FOR_BACKUP` decimal(10,0) DEFAULT NULL,
  `TRG_BACKUP` smallint(6) DEFAULT NULL,
  `TRG_VOLUME_COUNT` decimal(10,0) DEFAULT NULL,
  `TRG_CLUSTER_NAME` varchar(32) DEFAULT NULL,
  `TRG_CLUSTER_WEIGHT` decimal(10,0) DEFAULT NULL,
  PRIMARY KEY (`TRG_NAME`),
  KEY `TRANSFER_GROUP_ibfk_1` (`HOS_NAME_FOR_BACKUP`),
  CONSTRAINT `TRANSFER_GROUP_ibfk_1` FOREIGN KEY (`HOS_NAME_FOR_BACKUP`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `TRANSFER_GROUP`
--

LOCK TABLES `TRANSFER_GROUP` WRITE;
/*!40000 ALTER TABLE `TRANSFER_GROUP` DISABLE KEYS */;
INSERT INTO `TRANSFER_GROUP` VALUES
('internet','internet transfer group (primary)',1,1,2,0,1,4,0,4,'INTERNET',100);
/*!40000 ALTER TABLE `TRANSFER_GROUP` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `TRANSFER_TRACE`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `TRANSFER_TRACE` (
  `TRT_ID` bigint(20) NOT NULL DEFAULT 0,
  `DAT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `HOS_NAME` decimal(10,0) DEFAULT NULL,
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `TRS_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `TRT_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `TRT_PROTOCOL` varchar(16) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `TRT_ERROR` smallint(6) NOT NULL DEFAULT 0,
  `TRT_TEXT` text CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  PRIMARY KEY (`TRT_ID`),
  KEY `TRANSFER_TRACE_DES_NAME_TRT_TIME` (`DES_NAME`,`TRT_TIME`),
  KEY `TRANSFER_TRACE_DAT_ID` (`DAT_ID`),
  KEY `TRANSFER_TRACE_TRT_TIME` (`TRT_TIME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `TRANSFER_HISTORY`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `TRANSFER_HISTORY` (
  `TRH_ID` bigint(20) NOT NULL DEFAULT 0,
  `HOS_NAME` decimal(10,0) DEFAULT NULL,
  `DAT_ID` decimal(10,0) NOT NULL DEFAULT 0,
  `STA_CODE` varchar(4) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TRH_TIME` decimal(20,0) NOT NULL DEFAULT 0,
  `TRH_SENT` bigint(20) NOT NULL DEFAULT 0,
  `TRH_COMMENT` varchar(255) DEFAULT NULL,
  `TRH_USER_STATUS` varchar(64) DEFAULT NULL,
  `TRH_ERROR` smallint(6) NOT NULL DEFAULT 0,
  `DES_NAME` varchar(32) DEFAULT NULL,
  `TRS_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  PRIMARY KEY (`TRH_ID`),
  KEY `HOS_NAME` (`HOS_NAME`),
  KEY `DAT_ID` (`DAT_ID`),
  KEY `TRANSFER_HISTORY_DES_NAME_TRH_TIME` (`DES_NAME`,`TRH_TIME`),
  CONSTRAINT `TRANSFER_HISTORY_ibfk_1` FOREIGN KEY (`HOS_NAME`) REFERENCES `HOST` (`HOS_NAME`),
  CONSTRAINT `TRANSFER_HISTORY_ibfk_2` FOREIGN KEY (`DAT_ID`) REFERENCES `DATA_TRANSFER` (`DAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `TRANSFER_METHOD`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `TRANSFER_METHOD` (
  `TME_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `ECM_NAME` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TME_VALUE` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `TME_RESTRICT` smallint(6) NOT NULL DEFAULT 0,
  `TME_RESOLVE` smallint(6) NOT NULL DEFAULT 0,
  `TME_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `TME_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  PRIMARY KEY (`TME_NAME`),
  KEY `ECM_NAME` (`ECM_NAME`),
  CONSTRAINT `TRANSFER_METHOD_ibfk_1` FOREIGN KEY (`ECM_NAME`) REFERENCES `ECTRANS_MODULE` (`ECM_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `TRANSFER_METHOD`
--

LOCK TABLES `TRANSFER_METHOD` WRITE;
/*!40000 ALTER TABLE `TRANSFER_METHOD` DISABLE KEYS */;
INSERT INTO `TRANSFER_METHOD` VALUES
('genericAzure','azure','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'Microsoft Azure protocol implementation (azure-storage-blob-12.14.3)',1),
('genericFdb','fdb','$msuser[host]',0,0,'FDB remote archive and retrieval',1),
('genericFtp','ftp','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'FTP protocol implementation',1),
('genericFtps','ftps','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'FTPS protocol implementation (Apache Commons Net)',1),
('genericGcs','gcs','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'Google Cloud Storage protocol implementation (google-cloud-storage-2.38.0)',1),
('genericHttp','http','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'HTTP/S & MQTT protocol implementation (httpclient5-5.3.1/paho.mqttv5-1.2.5)',1),
('genericPortal','portal','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'Notification only with no data transfer',1),
('genericS3','s3','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'Amazon S3 protocol implementation (aws-java-sdk-bundle-1.12.547)',1),
('genericSftp','sftp','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'SFTP protocol implementation (jsch-0.2.17)',1),
('genericTest','test','$msuser[dir]$target',0,1,'Test method to simulate data transfers',1),
('genericWebdav','webdav','$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target',0,1,'WebDAV protocol implementation (jackrabbit-webdav-2.22.3)',1);
/*!40000 ALTER TABLE `TRANSFER_METHOD` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `TRANSFER_SERVER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `TRANSFER_SERVER` (
  `TRS_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TRG_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `TRS_MAX_TRANSFERS` decimal(10,0) DEFAULT NULL,
  `TRS_MAX_INACTIVITY` decimal(10,0) NOT NULL DEFAULT 0,
  `TRS_LAST_UPDATE` decimal(20,0) DEFAULT NULL,
  `TRS_HOST` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `TRS_PORT` decimal(10,0) NOT NULL DEFAULT 0,
  `TRS_CHECK` smallint(6) NOT NULL DEFAULT 0,
  `TRS_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `TRS_REPLICATE` smallint(6) NOT NULL DEFAULT 1,
  `HOS_NAME_FOR_REPLICATION` decimal(10,0) DEFAULT NULL,
  PRIMARY KEY (`TRS_NAME`),
  KEY `TRG_NAME` (`TRG_NAME`),
  KEY `TRANSFER_SERVER_ibfk_2` (`HOS_NAME_FOR_REPLICATION`),
  CONSTRAINT `TRANSFER_SERVER_ibfk_1` FOREIGN KEY (`TRG_NAME`) REFERENCES `TRANSFER_GROUP` (`TRG_NAME`),
  CONSTRAINT `TRANSFER_SERVER_ibfk_2` FOREIGN KEY (`HOS_NAME_FOR_REPLICATION`) REFERENCES `HOST` (`HOS_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `TRANSFER_SERVER`
--

LOCK TABLES `TRANSFER_SERVER` WRITE;
/*!40000 ALTER TABLE `TRANSFER_SERVER` DISABLE KEYS */;
INSERT INTO `TRANSFER_SERVER` VALUES
('ecpds-mover','internet',NULL,0,1759149642865,'',7640,0,1,0,1);
/*!40000 ALTER TABLE `TRANSFER_SERVER` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `TRANSFER_STATISTICS`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `TRANSFER_STATISTICS` (
  `TST_ID` bigint(20) NOT NULL AUTO_INCREMENT,
  `DAT_ID` decimal(10,0) NOT NULL,
  `TST_START_TIME` decimal(20,0) NOT NULL,
  `TST_END_TIME` decimal(20,0) NOT NULL,
  `TST_LOCAL_ADDRESS` varchar(64) DEFAULT NULL,
  `TST_REMOTE_ADDRESS` varchar(64) DEFAULT NULL,
  `TST_RTT_MS` double DEFAULT NULL,
  `TST_BYTES_SENT` bigint(20) DEFAULT NULL,
  `TST_BYTES_RECEIVED` bigint(20) DEFAULT NULL,
  `TST_PACING_RATE_BPS` bigint(20) DEFAULT NULL,
  `TST_DELIVERY_RATE_BPS` bigint(20) DEFAULT NULL,
  `TST_CWND` int DEFAULT NULL,
  `TST_SEGS_OUT` int DEFAULT NULL,
  `TST_SEGS_IN` int DEFAULT NULL,
  `TST_RAW` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `TST_REQUEUE_HISTORY` int NOT NULL DEFAULT 0,
  PRIMARY KEY (`TST_ID`),
  KEY `DAT_ID` (`DAT_ID`),
  KEY `WEATHER_STATISTICS_SENDING_INDEX` (`DAT_ID`,`TST_REQUEUE_HISTORY`),
  CONSTRAINT `TRANSFER_STATISTICS_ibfk_1` FOREIGN KEY (`DAT_ID`) REFERENCES `DATA_TRANSFER` (`DAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Network Weather identities are separate from the legacy socket writer.
-- These tables are provisioned for fresh installations only. Runtime use
-- requires an explicit schema capability check and an enabled writer.
--
CREATE TABLE `WEATHER_SENDING` (
  `NWS_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `DAT_ID` decimal(10,0) NOT NULL,
  `NWS_SENDING_INDEX` int NOT NULL,
  `NWS_EVENT_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `NWS_SOURCE_EPOCH` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `NWS_SOURCE` varchar(128) NOT NULL,
  `NWS_DESTINATION` varchar(32) NOT NULL,
  `NWS_HOST` varchar(32) NOT NULL,
  `NWS_CONFIGURED_TARGET` varchar(255) NOT NULL,
  `NWS_PROTOCOL` varchar(128) NOT NULL,
  `NWS_LEG` varchar(32) NOT NULL,
  `NWS_OUTCOME` varchar(16) NOT NULL,
  `NWS_CATEGORY` varchar(32) NOT NULL,
  `NWS_SOURCE_TIME` bigint NOT NULL,
  PRIMARY KEY (`NWS_ID`),
  UNIQUE KEY `WEATHER_SENDING_TRANSFER_INDEX` (`DAT_ID`,`NWS_SENDING_INDEX`),
  UNIQUE KEY `WEATHER_SENDING_EVENT` (`NWS_EVENT_ID`),
  CONSTRAINT `WEATHER_SENDING_TRANSFER_FK` FOREIGN KEY (`DAT_ID`)
    REFERENCES `DATA_TRANSFER` (`DAT_ID`) ON DELETE CASCADE,
  CONSTRAINT `WEATHER_SENDING_INDEX_CHECK` CHECK (`NWS_SENDING_INDEX` >= 0),
  CONSTRAINT `WEATHER_SENDING_OUTCOME_CHECK`
    CHECK (`NWS_OUTCOME` IN ('SUCCESS','FAILURE','CANCELLED','UNKNOWN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE `WEATHER_CONNECTION` (
  `NWS_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `NWC_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `TST_ID` bigint(20) NOT NULL,
  PRIMARY KEY (`NWS_ID`,`NWC_ID`),
  UNIQUE KEY `WEATHER_CONNECTION_STATISTICS` (`TST_ID`),
  CONSTRAINT `WEATHER_CONNECTION_SENDING_FK` FOREIGN KEY (`NWS_ID`)
    REFERENCES `WEATHER_SENDING` (`NWS_ID`) ON DELETE CASCADE,
  CONSTRAINT `WEATHER_CONNECTION_STATISTICS_FK` FOREIGN KEY (`TST_ID`)
    REFERENCES `TRANSFER_STATISTICS` (`TST_ID`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

--
-- Table structure for table `URL`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `URL` (
  `URL_NAME` varchar(255) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  PRIMARY KEY (`URL_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `URL`
--

LOCK TABLES `URL` WRITE;
/*!40000 ALTER TABLE `URL` DISABLE KEYS */;
INSERT INTO `URL` VALUES
('/do/'),
('/do/admin'),
('/do/admin/'),
('/do/datafile'),
('/do/datafile/'),
('/do/datafile/datafile'),
('/do/datafile/datafile/'),
('/do/datafile/datafile/edit/'),
('/do/datafile/metadata'),
('/do/datafile/metadata/'),
('/do/monitoring'),
('/do/monitoring/'),
('/do/product/'),
('/do/transfer'),
('/do/transfer/'),
('/do/transfer/data/'),
('/do/transfer/destination'),
('/do/transfer/destination/'),
('/do/transfer/destination/associations/'),
('/do/transfer/destination/deletions/'),
('/do/transfer/destination/edit/'),
('/do/transfer/destination/aviso_demo'),
('/do/transfer/destination/ecmwf_indexed_to_fdb'),
('/do/transfer/destination/ecmwf_whole_to_fdb'),
('/do/transfer/destination/efas_iconeu_opendata'),
('/do/transfer/destination/fdb_to_portal'),
('/do/transfer/destination/hourly_aq'),
('/do/transfer/destination/mqtt_demo'),
('/do/transfer/destination/hostsStatus/aviso_demo'),
('/do/transfer/destination/hostsStatus/ecmwf_indexed_to_fdb'),
('/do/transfer/destination/hostsStatus/ecmwf_whole_to_fdb'),
('/do/transfer/destination/hostsStatus/efas_iconeu_opendata'),
('/do/transfer/destination/hostsStatus/fdb_to_portal'),
('/do/transfer/destination/hostsStatus/hourly_aq'),
('/do/transfer/destination/hostsStatus/mqtt_demo'),
('/do/transfer/destination/hostsStatus/s2s_kwbc_enfo'),
('/do/transfer/destination/hostsStatus/wis2_sbo'),
('/do/transfer/destination/metadata/aviso_demo'),
('/do/transfer/destination/metadata/ecmwf_indexed_to_fdb'),
('/do/transfer/destination/metadata/ecmwf_whole_to_fdb'),
('/do/transfer/destination/metadata/efas_iconeu_opendata'),
('/do/transfer/destination/metadata/fdb_to_portal'),
('/do/transfer/destination/metadata/hourly_aq'),
('/do/transfer/destination/metadata/mqtt_demo'),
('/do/transfer/destination/metadata/s2s_kwbc_enfo'),
('/do/transfer/destination/metadata/wis2_sbo'),
('/do/transfer/destination/operations/aviso_demo/'),
('/do/transfer/destination/operations/ecmwf_indexed_to_fdb/'),
('/do/transfer/destination/operations/ecmwf_whole_to_fdb/'),
('/do/transfer/destination/operations/efas_iconeu_opendata/'),
('/do/transfer/destination/operations/fdb_to_portal/'),
('/do/transfer/destination/operations/hourly_aq/'),
('/do/transfer/destination/operations/mqtt_demo/'),
('/do/transfer/destination/operations/s2s_kwbc_enfo/'),
('/do/transfer/destination/operations/wis2_sbo/'),
('/do/transfer/destination/s2s_kwbc_enfo'),
('/do/transfer/destination/wis2_sbo'),
('/do/transfer/host'),
('/do/transfer/host/'),
('/do/transfer/host/list'),
('/do/transfer/mapjson'),
('/do/transfer/host/edit/'),
('/do/transfer/host/edit/geoIp'),
('/do/transfer/host/edit/getOutput/'),
('/do/transfer/host/edit/getReport/'),
('/do/transfer/host/edit/resetStats/'),
('/do/transfer/method'),
('/do/transfer/method/'),
('/do/transfer/module'),
('/do/transfer/module/'),
('/do/user'),
('/do/user/'),
('/do/user/api'),
('/do/user/api/'),
('/do/user/api/events'),
('/do/user/api/edit/'),
('/do/user/rotationGrants/'),
('/do/user/category/edit/'),
('/do/user/event/edit/'),
('/do/user/resource/edit/'),
('/do/user/user/edit/');
/*!40000 ALTER TABLE `URL` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `FEEDBACK`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `FEEDBACK` (
  `FBK_ID`        bigint(20) NOT NULL AUTO_INCREMENT,
  `WEU_ID`        varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
  `FBK_TIME`      decimal(20,0) NOT NULL,
  `FBK_RATING`    tinyint(4) NOT NULL,
  `FBK_COMMENT`   text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `FBK_USAGE`     varchar(32) DEFAULT NULL,
  `FBK_COMPONENT` varchar(32) DEFAULT NULL,
  `FBK_CONTACT`   varchar(255) DEFAULT NULL,
  `FBK_ONE_THING` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `FBK_RECOMMEND` tinyint(1) DEFAULT NULL,
  `FBK_QUOTE_OK`  tinyint(1) NOT NULL DEFAULT 0,
  `FBK_REVIEWED`  tinyint(1) NOT NULL DEFAULT 0,
  PRIMARY KEY (`FBK_ID`),
  CONSTRAINT `FEEDBACK_ibfk_1` FOREIGN KEY (`WEU_ID`) REFERENCES `WEB_USER` (`WEU_ID`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `WEB_USER`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `WEB_USER` (
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `WEU_NAME` varchar(255) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `WEU_LAST_LOGIN` decimal(20,0) DEFAULT NULL,
  `WEU_LAST_LOGIN_HOST` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `WEU_ACTIVE` smallint(6) NOT NULL DEFAULT 0,
  `WEU_ENVIRONMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `WEU_PASSWORD` varchar(64) DEFAULT NULL,
  `WEU_PASSWORD_HASH` varchar(255) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  PRIMARY KEY (`WEU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `WEB_USER`
--

LOCK TABLES `WEB_USER` WRITE;
/*!40000 ALTER TABLE `WEB_USER` DISABLE KEYS */;
INSERT INTO `WEB_USER` (`WEU_ID`,`WEU_NAME`,`WEU_LAST_LOGIN`,`WEU_LAST_LOGIN_HOST`,`WEU_ACTIVE`,`WEU_ENVIRONMENT`,`WEU_PASSWORD`) VALUES
('admin','Administrator',1759157732142,'[0:0:0:0:0:0:0:1]',1,'','admin2021'),
('monitor','End User',NULL,NULL,1,'','monitor2021'),
('operator','Operator',NULL,NULL,1,'','operator2021');
/*!40000 ALTER TABLE `WEB_USER` ENABLE KEYS */;
UNLOCK TABLES;

CREATE TABLE IF NOT EXISTS PERSONAL_TOKEN (
  PAT_ID char(22) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PAT_OWNER varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PAT_NAME varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PAT_DIGEST char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PAT_CLIENT varchar(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PAT_SCOPES varchar(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PAT_DESTINATIONS text CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  PAT_ISSUER varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PAT_RESOURCE varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
  PAT_CREATED bigint NOT NULL,
  PAT_EXPIRES bigint NOT NULL,
  PAT_LAST_USED bigint NOT NULL DEFAULT 0,
  PAT_REVOKED boolean NOT NULL DEFAULT 0,
  PRIMARY KEY (PAT_ID),
  KEY PAT_OWNER_IDX (PAT_OWNER, PAT_CREATED),
  CONSTRAINT PAT_OWNER_FK FOREIGN KEY (PAT_OWNER) REFERENCES WEB_USER (WEU_ID) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_ROTATION_GRANT` (
  `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  PRIMARY KEY (`DES_NAME`,`WEU_ID`),
  CONSTRAINT `HPRG_DESTINATION_FK` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`) ON DELETE CASCADE,
  CONSTRAINT `HPRG_USER_FK` FOREIGN KEY (`WEU_ID`) REFERENCES `WEB_USER` (`WEU_ID`) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_DELIVERY` (
  `HPD_ID` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPD_REFERENCE` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPD_TRANSFER` bigint unsigned NOT NULL,
  `HPD_MOVER` varchar(255) NOT NULL,
  `HPD_KEY` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPD_ROUTE` varchar(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPD_CONTEXT` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPD_STATE` enum('DISPATCHING','ACKNOWLEDGED','SUCCEEDED','FAILED') NOT NULL DEFAULT 'DISPATCHING',
  `HPD_RECEIPT` text CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `HPD_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  `HPD_SUCCEEDED_AT` timestamp(6) NULL DEFAULT NULL,
  PRIMARY KEY (`HPD_ID`),
  KEY `HPD_REFERENCE_INDEX` (`HPD_REFERENCE`),
  KEY `HPD_TRANSFER_STATE` (`HPD_TRANSFER`,`HPD_STATE`),
  CONSTRAINT `HPD_REFERENCE_FK` FOREIGN KEY (`HPD_REFERENCE`) REFERENCES `HOST_PASSWORD_ACTIVATION` (`HPA_REF`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `HOST_PASSWORD_RETIREMENT` (
  `HPT_REFERENCE` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HOS_NAME` decimal(10,0) NOT NULL,
  `HPT_SUCCESSOR` char(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `HPT_STATE` enum('DESTROYING','DESTROYED') NOT NULL,
  `HPT_AT` timestamp(6) NOT NULL DEFAULT current_timestamp(6),
  `HPT_DESTROYED_AT` timestamp(6) NULL DEFAULT NULL,
  PRIMARY KEY (`HPT_REFERENCE`),
  CONSTRAINT `HPT_REFERENCE_FK` FOREIGN KEY (`HPT_REFERENCE`) REFERENCES `HOST_PASSWORD_ACTIVATION` (`HPA_REF`),
  CONSTRAINT `HPT_SUCCESSOR_FK` FOREIGN KEY (`HPT_SUCCESSOR`) REFERENCES `HOST_PASSWORD_ACTIVATION` (`HPA_REF`)
) ENGINE=InnoDB;

--
-- Table structure for table `WEU_CAT`
--

/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8mb4 */;
CREATE TABLE `WEU_CAT` (
  `WEU_ID` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `CAT_ID` bigint(20) NOT NULL DEFAULT 0,
  PRIMARY KEY (`WEU_ID`,`CAT_ID`),
  KEY `CAT_ID` (`CAT_ID`),
  CONSTRAINT `WEU_CAT_ibfk_1` FOREIGN KEY (`WEU_ID`) REFERENCES `WEB_USER` (`WEU_ID`),
  CONSTRAINT `WEU_CAT_ibfk_2` FOREIGN KEY (`CAT_ID`) REFERENCES `CATEGORY` (`CAT_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `WEU_CAT`
--

LOCK TABLES `WEU_CAT` WRITE;
/*!40000 ALTER TABLE `WEU_CAT` DISABLE KEYS */;
INSERT INTO `WEU_CAT` VALUES
('admin',103),
('admin',104),
('admin',105),
('monitor',105),
('admin',1001),
('monitor',1001),
('admin',1002),
('admin',1003),
('admin',1004),
('admin',1005),
('admin',10005),
('monitor',10005),
('admin',10052),
('monitor',10055),
('operator',103),
('operator',104),
('operator',1001),
('operator',1004),
('operator',10005),
('operator',10052);
/*!40000 ALTER TABLE `WEU_CAT` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*M!100616 SET NOTE_VERBOSITY=@OLD_NOTE_VERBOSITY */;

-- Dump completed on 2025-09-29 15:23:59

SET FOREIGN_KEY_CHECKS = 0;

-- ---------------------------------------------------------------
-- DESTINATION_META_FIELD: Metadata field definitions
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `DESTINATION_META_FIELD` (
  `DMF_ID`         INT            NOT NULL AUTO_INCREMENT,
  `DMF_NAME`       VARCHAR(64)    NOT NULL,
  `DMF_LABEL`      VARCHAR(128)   NOT NULL,
  `DMF_TYPE`       VARCHAR(32)    NOT NULL DEFAULT 'text',
  `DMF_CATEGORY`   VARCHAR(64)    NOT NULL DEFAULT 'General',
  `DMF_TOOLTIP`    VARCHAR(512)   DEFAULT NULL,
  `DMF_DEFAULT_VALUE` TEXT        DEFAULT NULL,
  `DMF_MAX_OCCURS` INT            NOT NULL DEFAULT 1,
  `DMF_POSITION`   INT            NOT NULL DEFAULT 0,
  `DMF_ACTIVE`     TINYINT(1)     NOT NULL DEFAULT 1,
  `DMF_EDITABLE`   TINYINT(1)     NOT NULL DEFAULT 1,
  PRIMARY KEY (`DMF_ID`),
  UNIQUE KEY `DMF_NAME_UQ` (`DMF_NAME`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------
-- DESTINATION_META_VALUE: Metadata values per destination
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `DESTINATION_META_VALUE` (
  `DMV_ID`       BIGINT         NOT NULL AUTO_INCREMENT,
  `DES_NAME`     VARCHAR(32)    CHARACTER SET latin1 COLLATE latin1_bin NOT NULL,
  `DMF_ID`       INT            NOT NULL,
  `DMV_VALUE`    TEXT           DEFAULT NULL,
  `DMV_POSITION` INT            NOT NULL DEFAULT 0,
  `DMV_UPDATED`  DATETIME       DEFAULT NULL,
  `DMV_BY`       VARCHAR(64)    DEFAULT NULL,
  `DMV_INCLUDE_IN_NOTES` TINYINT(1) NOT NULL DEFAULT 0,
  PRIMARY KEY (`DMV_ID`),
  KEY `DMV_DES_NAME_IDX` (`DES_NAME`),
  KEY `DMV_DMF_ID_IDX`   (`DMF_ID`),
  CONSTRAINT `DMV_DES_FK` FOREIGN KEY (`DES_NAME`) REFERENCES `DESTINATION` (`DES_NAME`) ON DELETE CASCADE,
  CONSTRAINT `DMV_DMF_FK` FOREIGN KEY (`DMF_ID`)   REFERENCES `DESTINATION_META_FIELD` (`DMF_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------
-- DESTINATION_META_FIELD_TYPE: Junction table linking fields to
-- specific DES_TYPEs (from DestinationOption). No rows = all types.
-- ---------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `DESTINATION_META_FIELD_TYPE` (
  `DMF_ID`   INT NOT NULL,
  `DES_TYPE` INT NOT NULL,
  PRIMARY KEY (`DMF_ID`, `DES_TYPE`),
  CONSTRAINT `DMFT_DMF_FK` FOREIGN KEY (`DMF_ID`) REFERENCES `DESTINATION_META_FIELD` (`DMF_ID`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Metadata field definitions (dissemination + acquisition)
INSERT IGNORE INTO `DESTINATION_META_FIELD` (`DMF_NAME`,`DMF_LABEL`,`DMF_TYPE`,`DMF_CATEGORY`,`DMF_TOOLTIP`,`DMF_MAX_OCCURS`,`DMF_POSITION`,`DMF_ACTIVE`) VALUES
('opsviewNotes','Opsview Notes','markdown','General','Information for operators, rendered as HTML and included in the Opsview note when "Include in Notes" is enabled',1,5,1),
('organisationWebPage','Organisation Web Page','url','General','URL of the organisation web page',1,10,1),
('SADNumber','SAD Number','text','General','SAD contract number',1,20,1),
('contractId','Contract ID','text','General','Contract identifier',1,30,1),
('generalComments','General Comments','textarea','General','General comments about this destination',1,40,1),
('disseminationChartsComments','Dissemination Charts Comments','textarea','General','Comments related to dissemination charts',1,50,1),
('computingRepresentative','Computing Representative','contact','Contacts','Main computing representative',-1,100,1),
('mainOperationalContact','Main Operational Contact','contact','Contacts','Main operational contact',-1,110,1),
('computerOperations','Computer Operations','contact','Contacts','Computer operations contact',-1,120,1),
('telecomOperators','Telecom Operators','contact','Contacts','Telecom operators contact',-1,130,1),
('meteorologists','Meteorologists','contact','Contacts','Meteorologist contact',-1,140,1),
('ecpdsContact','ECPDS Contact','contact','Contacts','ECPDS system contact',-1,150,1),
('ecmwfContact','ECMWF Contact','contact','Contacts','ECMWF point of contact',-1,160,1),
('technicalContact','Technical Contact','contact','Contacts','Technical contact',-1,170,1),
('meteorologicalContact','Meteorological Contact','contact','Contacts','Meteorological contact',-1,180,1),
('switchboard','Switchboard','switchboard','Contacts','Switchboard contact details',-1,190,1),
('mailGroup','Mail Group','mail-group','Contacts','Mail group for notifications',-1,200,1),
('documentationUrl','Documentation URL','url','Documentation','Link to documentation',1,300,1),
('documentationTechDoc','Technical Documentation','url','Documentation','Link to technical documentation',-1,310,1),
('agency','Agency','text','General','Data providing agency',1,1010,1),
('centreOfOrigin','Centre of Origin','text','General','Originating centre',1,1020,1),
('agencyWebPage','Agency Web Page','url','General','URL of agency web page',1,1030,1),
('sadNumber','SAD Number','text','General','SAD reference number',1,1040,1),
('dataDescription','Data Description','textarea','General','Description of the data',-1,1050,1),
('typeOfObservation','Type of Observation','text','Data','Type of observation',1,1100,1),
('importanceForAssimilation','Importance for Assimilation','text','Data','Importance rating for assimilation',1,1110,1),
('instrument','Instrument','text','Data','Instrument name',-1,1120,1),
('instrumentChannels','Instrument Channels','text','Data','Instrument channel information',-1,1130,1),
('dataFormat','Data Format','text','Data','Format of the data',1,1140,1),
('ecfsPath','ECFS Path','text','Storage','Path in ECFS storage',1,1200,1),
('onLineBackup','On-Line Backup','text','Storage','On-line backup location',1,1210,1),
('opsProcedureWebPage','Ops Procedure Web Page','url','Procedures','URL of operational procedures',1,1300,1),
('shiftProcedure','Shift Procedure','textarea','Procedures','Shift procedure description',-1,1310,1),
('analystProcedure','Analyst Procedure','textarea','Procedures','Analyst procedure description',-1,1320,1),
('warningInfo','Warning Information','textarea','Alerts','Warning information for operators',1,1400,1),
('metappsSystemChange','METAPPS System Change','textarea','Alerts','METAPPS system change information',-1,1410,1),
('phoneNumber','Phone Number','phone','Contacts','Contact phone number',-1,1500,1),
('contactInformation','Contact Information','contact','Contacts','Contact information',-1,1510,1),
('comments','Comments','textarea','General','General comments',-1,1600,1);

-- Seed junction table: dissemination fields → DES_TYPE=1, acquisition fields → DES_TYPE=0
INSERT IGNORE INTO `DESTINATION_META_FIELD_TYPE` (DMF_ID, DES_TYPE)
SELECT DMF_ID, 1 FROM DESTINATION_META_FIELD WHERE DMF_NAME IN (
  'organisationWebPage','SADNumber','contractId','generalComments','disseminationChartsComments',
  'computingRepresentative','mainOperationalContact','computerOperations','telecomOperators',
  'meteorologists','ecpdsContact','ecmwfContact','technicalContact','meteorologicalContact',
  'switchboard','mailGroup','documentationUrl','documentationTechDoc');
INSERT IGNORE INTO `DESTINATION_META_FIELD_TYPE` (DMF_ID, DES_TYPE)
SELECT DMF_ID, 0 FROM DESTINATION_META_FIELD WHERE DMF_NAME IN (
  'agency','centreOfOrigin','agencyWebPage','sadNumber','dataDescription',
  'typeOfObservation','importanceForAssimilation','instrument','instrumentChannels','dataFormat',
  'ecfsPath','onLineBackup','opsProcedureWebPage','shiftProcedure','analystProcedure',
  'warningInfo','metappsSystemChange','phoneNumber','contactInformation','comments');

-- API access tables


CREATE TABLE `API_CLIENT` (
  `APU_ID` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `APU_SECRET_HASH` varchar(128) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `APU_COMMENT` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `APU_ACTIVE` smallint(6) NOT NULL DEFAULT 1,
  `APU_CREATED` decimal(20,0) NOT NULL DEFAULT 0,
  `APU_LAST_USED` decimal(20,0) DEFAULT NULL,
  `APU_LAST_USED_HOST` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `COU_ISO` char(2) DEFAULT NULL,
  PRIMARY KEY (`APU_ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;

CREATE TABLE `API_PERMISSION` (
  `APU_ID` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `APP_PATTERN` varchar(256) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '',
  PRIMARY KEY (`APU_ID`,`APP_PATTERN`),
  CONSTRAINT `API_PERMISSION_ibfk_1` FOREIGN KEY (`APU_ID`) REFERENCES `API_CLIENT` (`APU_ID`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `API_EVENT` (
  `APE_ID` bigint(20) NOT NULL AUTO_INCREMENT,
  `APU_ID` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
  `APE_SERVICE` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT '',
  `APE_HOST` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `APE_DATE` decimal(20,0) NOT NULL DEFAULT 0,
  `APE_SUCCESS` smallint(6) NOT NULL DEFAULT 0,
  `APE_MESSAGE` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`APE_ID`),
  KEY `apiEventClientDate` (`APU_ID`,`APE_DATE`),
  KEY `apiEventDate` (`APE_DATE`),
  CONSTRAINT `API_EVENT_ibfk_1` FOREIGN KEY (`APU_ID`) REFERENCES `API_CLIENT` (`APU_ID`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET FOREIGN_KEY_CHECKS = 1;

-- Rotation grants must follow destination visibility.
CREATE TABLE HOST_PASSWORD_GRANT_LOCK (
  ID integer NOT NULL PRIMARY KEY
) ENGINE=InnoDB;

DELIMITER //
CREATE FUNCTION host_password_destination_visible(
  p_user varchar(32) CHARACTER SET latin1 COLLATE latin1_bin,
  p_destination varchar(32) CHARACTER SET latin1 COLLATE latin1_bin)
RETURNS integer READS SQL DATA
BEGIN
  DECLARE path varchar(255) CHARACTER SET latin1 COLLATE latin1_bin;
  DECLARE resource varchar(255) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL;
  DECLARE permitted integer DEFAULT 0;
  DECLARE CONTINUE HANDLER FOR NOT FOUND BEGIN END;
  IF p_destination IS NULL OR p_destination = '' OR
     LOCATE('/',p_destination) > 0 OR LOCATE(CHAR(92),p_destination) > 0 OR
     LOCATE('?',p_destination) > 0 OR LOCATE('#',p_destination) > 0 THEN
    RETURN 0;
  END IF;
  SET path = CONCAT('/do/transfer/destination/', REPLACE(p_destination, '-', '/'));
  SELECT URL_NAME INTO resource FROM URL WHERE URL_NAME=path LIMIT 1 LOCK IN SHARE MODE;
  IF resource IS NULL THEN
    SELECT URL_NAME INTO resource FROM CAT_URL
      WHERE RIGHT(URL_NAME, 1)='/' AND LEFT(path, CHAR_LENGTH(URL_NAME))=URL_NAME
      ORDER BY CHAR_LENGTH(URL_NAME) DESC LIMIT 1 LOCK IN SHARE MODE;
  END IF;
  IF resource IS NOT NULL THEN
    SELECT 1 INTO permitted FROM WEU_CAT W JOIN CAT_URL C ON C.CAT_ID=W.CAT_ID
      WHERE W.WEU_ID=p_user AND C.URL_NAME=resource LIMIT 1 LOCK IN SHARE MODE;
  END IF;
  RETURN permitted;
END//

CREATE PROCEDURE hpr_lock() READS SQL DATA
BEGIN
  DECLARE gate_id integer DEFAULT NULL;
  DECLARE CONTINUE HANDLER FOR NOT FOUND BEGIN END;
  SELECT ID INTO gate_id FROM HOST_PASSWORD_GRANT_LOCK WHERE ID=1 FOR UPDATE;
  IF gate_id IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Rotation grant lock unavailable'; END IF;
END//
CREATE PROCEDURE hpr_revoke_invisible() MODIFIES SQL DATA
BEGIN
  DELETE FROM HOST_PASSWORD_ROTATION_GRANT WHERE host_password_destination_visible(WEU_ID, DES_NAME)=0;
END//

CREATE TRIGGER hpr_grant_before_insert BEFORE INSERT ON HOST_PASSWORD_ROTATION_GRANT FOR EACH ROW
BEGIN
  CALL hpr_lock();
  IF host_password_destination_visible(NEW.WEU_ID, NEW.DES_NAME)=0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Rotation grant requires destination visibility';
  END IF;
END//
CREATE TRIGGER hpr_grant_before_update BEFORE UPDATE ON HOST_PASSWORD_ROTATION_GRANT FOR EACH ROW
BEGIN
  CALL hpr_lock();
  IF host_password_destination_visible(NEW.WEU_ID, NEW.DES_NAME)=0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Rotation grant requires destination visibility';
  END IF;
END//
CREATE TRIGGER hpr_weu_cat_before_delete BEFORE DELETE ON WEU_CAT FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_weu_cat_after_delete AFTER DELETE ON WEU_CAT FOR EACH ROW
BEGIN
  DELETE FROM HOST_PASSWORD_ROTATION_GRANT
    WHERE WEU_ID=OLD.WEU_ID AND host_password_destination_visible(WEU_ID, DES_NAME)=0;
END//
CREATE TRIGGER hpr_weu_cat_before_update BEFORE UPDATE ON WEU_CAT FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_weu_cat_after_update AFTER UPDATE ON WEU_CAT FOR EACH ROW
BEGIN
  DELETE FROM HOST_PASSWORD_ROTATION_GRANT
    WHERE WEU_ID=OLD.WEU_ID AND host_password_destination_visible(WEU_ID, DES_NAME)=0;
END//
CREATE TRIGGER hpr_cat_url_before_insert BEFORE INSERT ON CAT_URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_cat_url_after_insert AFTER INSERT ON CAT_URL FOR EACH ROW CALL hpr_revoke_invisible()//
CREATE TRIGGER hpr_cat_url_before_delete BEFORE DELETE ON CAT_URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_cat_url_after_delete AFTER DELETE ON CAT_URL FOR EACH ROW CALL hpr_revoke_invisible()//
CREATE TRIGGER hpr_cat_url_before_update BEFORE UPDATE ON CAT_URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_cat_url_after_update AFTER UPDATE ON CAT_URL FOR EACH ROW CALL hpr_revoke_invisible()//
CREATE TRIGGER hpr_url_before_insert BEFORE INSERT ON URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_url_after_insert AFTER INSERT ON URL FOR EACH ROW CALL hpr_revoke_invisible()//
CREATE TRIGGER hpr_url_before_delete BEFORE DELETE ON URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_url_after_delete AFTER DELETE ON URL FOR EACH ROW CALL hpr_revoke_invisible()//
CREATE TRIGGER hpr_url_before_update BEFORE UPDATE ON URL FOR EACH ROW CALL hpr_lock()//
CREATE TRIGGER hpr_url_after_update AFTER UPDATE ON URL FOR EACH ROW CALL hpr_revoke_invisible()//
DELIMITER ;

INSERT INTO HOST_PASSWORD_GRANT_LOCK VALUES (1);

-- Demo destinations that retrieve open data (BUFR, ODIM-HDF5, GeoJSON, NetCDF-4, Shapefile, GeoTIFF, ORC, Avro, Parquet,
-- Arrow) from public sources. They are stopped: the operator starts the ones to try. Keep in step with
-- docs/getting-started/standalone.md.
START TRANSACTION;
INSERT INTO `HOST_STATS` VALUES (110,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (110,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (110,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (110,'admin','genericHttp','','',1,3,15000,'DWD open data (opendata.dwd.de): BUFR, ODIM-HDF5 and GeoJSON. Terms of use: https://www.dwd.de/EN/service/copyright/copyright_node.html','opendata.dwd.de','$(js:var now = new Date();\nfunction hour(back) {\n  return new Date(now.getTime() - back * 3600000).toISOString().slice(0, 13).replace(/[-T]/g, "");\n}\nfunction hours(count) {\n  var list = [];\n  for (var i = 0; i < count; i++) list.push(hour(i));\n  return "(" + list.join("|") + ")";\n}\nvar reports = "/weather/weather_reports/";\nvar synop = "Z__C_EDZW_" + hours(2) + ".*";\nreturn reports + "synoptic/germany/{" + synop + "[.]bin}\\n" +\n  reports + "synoptic/germany/geojson/{" + synop + "[.]geojson[.]gz}\\n" +\n  reports + "radiosonde/bufr/{Z__C_EDZW_" + hours(1) + ".*[.]bin}\\n" +\n  "/weather/radar/sites/sweep_vol_v/boo/hdf5/filter_simple/{.*vradh_00-" + hours(1) + ".*}\\n";)','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.attribute = "href"\nhttp.listRecursive = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_dwd_opendata_source','none','internet',0,'Acquisition',600000,110,110,110);
INSERT INTO `DESTINATION` VALUES ('demo_dwd_opendata','anonymous','de',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: DWD open data, the latest BUFR synoptic and radiosonde reports, ODIM-HDF5 radar sweeps and GeoJSON station observations. Start the destination to retrieve them; files are small (about 25 MB in total).',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_dwd_opendata',9,0),('demo_dwd_opendata',110,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_dwd_opendata');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_dwd_opendata');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_dwd_opendata');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_dwd_opendata');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_dwd_opendata');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_dwd_opendata');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_dwd_opendata');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_dwd_opendata/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_dwd_opendata/');
INSERT INTO `HOST_STATS` VALUES (111,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (111,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (111,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (111,'admin','genericHttp','','',1,3,15000,'NOAA NCEI optimum interpolation SST (US Government data, public domain).','www.ncei.noaa.gov','$(js:var base = "/data/sea-surface-temperature-optimum-interpolation/v2.1/access/avhrr/";\nvar result = "";\nfor (var back = 2; back <= 4; back++) {\n  var day = new Date(Date.now() - back * 86400000).toISOString().slice(0, 10).replace(/-/g, "");\n  result += base + day.slice(0, 6) + "/{oisst-avhrr-v02r01[.]" + day + ".*[.]nc}\\n";\n}\nreturn result;)','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.attribute = "href"\nhttp.listRecursive = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_noaa_oisst_source','none','internet',0,'Acquisition',600000,111,111,111);
INSERT INTO `DESTINATION` VALUES ('demo_noaa_oisst','anonymous','us',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: NOAA OISST v2.1 daily sea surface temperature (NetCDF-4, 1.5 MB per day, three days). Start the destination to retrieve it.',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_noaa_oisst',9,0),('demo_noaa_oisst',111,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_noaa_oisst');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_noaa_oisst');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_noaa_oisst');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_noaa_oisst');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_noaa_oisst');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_noaa_oisst');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_noaa_oisst');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_noaa_oisst/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_noaa_oisst/');
INSERT INTO `HOST_STATS` VALUES (112,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (112,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (112,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (112,'admin','genericHttp','','',1,3,15000,'Natural Earth (public domain): https://www.naturalearthdata.com/about/terms-of-use/','naciscdn.org','/naturalearth/110m/cultural/ne_110m_admin_0_countries.zip\n','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.urlIsFile = "yes"\nhttp.urldir = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_natural_earth_source','none','internet',0,'Acquisition',600000,112,112,112);
INSERT INTO `DESTINATION` VALUES ('demo_natural_earth','anonymous','ex',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: Natural Earth 110m countries (zipped Shapefile, public domain). Start the destination to retrieve it.',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_natural_earth',9,0),('demo_natural_earth',112,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_natural_earth');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_natural_earth');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_natural_earth');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_natural_earth');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_natural_earth');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_natural_earth');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_natural_earth');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_natural_earth/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_natural_earth/');
INSERT INTO `HOST_STATS` VALUES (113,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (113,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (113,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (113,'admin','genericHttp','','',1,3,15000,'rasterio test data (BSD-3-Clause): https://github.com/rasterio/rasterio','raw.githubusercontent.com','/rasterio/rasterio/main/tests/data/RGB.byte.tif\n','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.urlIsFile = "yes"\nhttp.urldir = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_geotiff_source','none','internet',0,'Acquisition',600000,113,113,113);
INSERT INTO `DESTINATION` VALUES ('demo_geotiff','anonymous','ex',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: a small GeoTIFF in UTM coordinates, from the rasterio test data (BSD-3-Clause). Start the destination to retrieve it.',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_geotiff',9,0),('demo_geotiff',113,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_geotiff');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_geotiff');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_geotiff');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_geotiff');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_geotiff');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_geotiff');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_geotiff');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_geotiff/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_geotiff/');
INSERT INTO `HOST_STATS` VALUES (114,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (114,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (114,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (114,'admin','genericHttp','','',1,3,15000,'Apache Software Foundation test data (Apache-2.0): ORC, Avro, Parquet and Arrow.','raw.githubusercontent.com','/apache/orc/main/examples/TestOrcFile.test1.orc\n/apache/avro/main/share/test/data/weather.avro\n/apache/parquet-testing/master/data/alltypes_plain.parquet\n/apache/arrow-testing/master/data/arrow-ipc-stream/integration/cpp-21.0.0/generated_primitive.arrow_file\n','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.urlIsFile = "yes"\nhttp.urldir = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_columnar_source','none','internet',0,'Acquisition',600000,114,114,114);
INSERT INTO `DESTINATION` VALUES ('demo_columnar','anonymous','ex',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: small Apache ORC, Avro, Parquet and Arrow IPC sample files (Apache-2.0). Start the destination to retrieve them.',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_columnar',9,0),('demo_columnar',114,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_columnar');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_columnar');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_columnar');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_columnar');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_columnar');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_columnar');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_columnar');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_columnar/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_columnar/');

INSERT INTO `HOST_STATS` VALUES (115,0,0,0,0,NULL);
INSERT INTO `HOST_LOCATION` VALUES (115,NULL,NULL,NULL);
INSERT INTO `HOST_OUTPUT` VALUES (115,NULL,NULL);
INSERT INTO `HOST` (HOS_NAME,ECU_NAME,TME_NAME,HOS_LOGIN,HOS_PASSWD,HOS_MAX_CONNECTIONS,HOS_RETRY_COUNT,HOS_RETRY_FREQUENCY,HOS_COMMENT,HOS_HOST,HOS_DIR,HOS_DATA,HOS_ACTIVE,HOS_NETWORK_NAME,HOS_NETWORK_CODE,HOS_NICKNAME,HOS_FILTER_NAME,TRG_NAME,HOS_AUTOMATIC_LOCATION,HOS_TYPE,HOS_ACQUISITION_FREQUENCY,HST_ID,HLO_ID,HOU_ID) VALUES (115,'admin','genericHttp','','',1,3,15000,'NOAA Climate Prediction Center GeoTIFF grids (US Government data, public domain).','ftp.cpc.ncep.noaa.gov','$(js:var day = new Date(Date.now() - 2 * 86400000).toISOString().slice(0, 10).replace(/-/g, "");\nreturn "/GIS/GRADS_GIS/GeoTIFF/Global_Precip_Monitoring/" + day + "/{(accum_00[17]|anom_001)day[.]tif}\\n";)','acquisition.lifetime = "PT48H"\nacquisition.requeueonsamesize = "no"\nacquisition.requeueonupdate = "no"\nacquisition.requeueOnFailure = "no"\nhttp.scheme = "https"\nhttp.port = "443"\nhttp.useHead = "yes"\nhttp.listMaxThreads = "4"\nectrans.usednsname = "yes"\nectrans.connectTimeOut = "PT30S"\nectrans.getTimeOut = "PT5M"\nhttp.attribute = "href"\nhttp.listRecursive = "no"\n###### END-OF-PROPERTIES ######\n',1,'Internet','I','demo_noaa_cpc_source','none','internet',0,'Acquisition',600000,115,115,115);
INSERT INTO `DESTINATION` VALUES ('demo_noaa_cpc','anonymous','us',0,0,5,-1,30000,2,600000,0,'',0,0,0,0,1,'Demo: NOAA CPC global daily precipitation and anomaly as GeoTIFF (float32, EPSG:4326, about 1 MB each; public domain). Start the destination to retrieve them.',0,1200000,0,0,NULL,10000,1,'STOP','admin',1,0,0,'none',NULL,1,0,-1,0,'yyyyMMdd',0,'internet','scheduler.standby = "yes"\n###### END-OF-PROPERTIES ######\n');
INSERT INTO `ASSOCIATION` VALUES ('demo_noaa_cpc',9,0),('demo_noaa_cpc',115,0);
INSERT INTO `POLICY_ASSOCIATION` VALUES ('test_destinations','demo_noaa_cpc');
INSERT INTO `URL` VALUES ('/do/transfer/destination/demo_noaa_cpc');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/demo_noaa_cpc');
INSERT INTO `URL` VALUES ('/do/transfer/destination/hostsStatus/demo_noaa_cpc');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/hostsStatus/demo_noaa_cpc');
INSERT INTO `URL` VALUES ('/do/transfer/destination/metadata/demo_noaa_cpc');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/metadata/demo_noaa_cpc');
INSERT INTO `URL` VALUES ('/do/transfer/destination/operations/demo_noaa_cpc/');
INSERT INTO `CAT_URL` VALUES (10052,'/do/transfer/destination/operations/demo_noaa_cpc/');
COMMIT;
