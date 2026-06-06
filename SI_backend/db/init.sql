-- Create Database
CREATE DATABASE IF NOT EXISTS `si_db` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE `si_db`;

-- User Table
CREATE TABLE IF NOT EXISTS `user` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'Primary Key',
    `username` VARCHAR(50) NOT NULL COMMENT 'Username',
    `password` VARCHAR(100) NOT NULL COMMENT 'Password',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'Creation Time',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Update Time',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='User Information Table';

-- Translation Task Table
CREATE TABLE IF NOT EXISTS `translation_task` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'Primary Key',
    `user_id` BIGINT NOT NULL COMMENT 'User ID',
    `source_lang` VARCHAR(20) NOT NULL COMMENT 'Source Language',
    `target_lang` VARCHAR(20) NOT NULL COMMENT 'Target Language',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT 'Status: 0-In Progress, 1-Completed, 2-Failed',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'Creation Time',
    `updated_at` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Update Time',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    CONSTRAINT `fk_translation_task_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Translation Task Table';

-- Translation Record Table
CREATE TABLE IF NOT EXISTS `translation_record` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'Primary Key',
    `task_id` BIGINT NOT NULL COMMENT 'Task ID',
    `original_text` TEXT NOT NULL COMMENT 'Original Text (ASR)',
    `translated_text` TEXT NOT NULL COMMENT 'Translated Text (LLM)',
    `start_time` BIGINT NOT NULL COMMENT 'Start Time (ms)',
    `end_time` BIGINT NOT NULL COMMENT 'End Time (ms)',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'Creation Time',
    PRIMARY KEY (`id`),
    KEY `idx_task_id` (`task_id`),
    CONSTRAINT `fk_translation_record_task` FOREIGN KEY (`task_id`) REFERENCES `translation_task` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Translation Record Table';

-- Error Correction Log Table
CREATE TABLE IF NOT EXISTS `correction_log` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'Primary Key',
    `record_id` BIGINT NOT NULL COMMENT 'Translation Record ID',
    `old_translated_text` TEXT NOT NULL COMMENT 'Old Translated Text',
    `new_translated_text` TEXT NOT NULL COMMENT 'New Translated Text',
    `correction_reason` VARCHAR(255) DEFAULT NULL COMMENT 'Reason for correction',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT 'Creation Time',
    PRIMARY KEY (`id`),
    KEY `idx_record_id` (`record_id`),
    CONSTRAINT `fk_correction_log_record` FOREIGN KEY (`record_id`) REFERENCES `translation_record` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Error Correction Log Table';

-- Insert dummy user
INSERT IGNORE INTO `user` (`username`, `password`) VALUES ('admin', 'admin123');

-- Insert default translation task (referenced by AiService task_id=1)
INSERT IGNORE INTO `translation_task` (`id`, `user_id`, `source_lang`, `target_lang`, `status`)
VALUES (1, 1, 'en', 'zh', 0);
