-- 骑手表（即时零售）
CREATE TABLE IF NOT EXISTS `ums_rider` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `rider_name` VARCHAR(64) DEFAULT NULL COMMENT '骑手姓名',
  `rider_phone` VARCHAR(32) DEFAULT NULL COMMENT '手机号',
  `id_card` VARCHAR(32) DEFAULT NULL COMMENT '身份证号',
  `rider_type` INT DEFAULT 1 COMMENT '骑手类型：1-专职，2-兼职',
  `latitude` DOUBLE DEFAULT NULL COMMENT '当前纬度',
  `longitude` DOUBLE DEFAULT NULL COMMENT '当前经度',
  `is_idle` INT DEFAULT 1 COMMENT '是否空闲：0-忙碌，1-空闲',
  `current_order_count` INT DEFAULT 0 COMMENT '当前订单数',
  `today_completed_orders` INT DEFAULT 0 COMMENT '今日完成订单数',
  `avg_delivery_minutes` DOUBLE DEFAULT NULL COMMENT '平均配送时长(分钟)',
  `rating` DOUBLE DEFAULT 5.0 COMMENT '评分（1-5）',
  `total_deliveries` INT DEFAULT 0 COMMENT '累计配送单数',
  `join_date` DATETIME DEFAULT NULL COMMENT '入职时间',
  `status` INT DEFAULT 1 COMMENT '状态：0-离职，1-在职，2-暂停接单',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `idx_phone` (`rider_phone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='骑手信息表';
