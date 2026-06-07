package com.si.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.si.entity.CorrectionLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface CorrectionLogMapper extends BaseMapper<CorrectionLog> {

    /**
     * 根据翻译记录ID查询修正日志
     */
    @Select("SELECT * FROM correction_log WHERE record_id = #{recordId} ORDER BY created_at DESC")
    List<CorrectionLog> selectByRecordId(Long recordId);

    /**
     * 查询最近 N 条修正日志
     */
    @Select("SELECT * FROM correction_log ORDER BY created_at DESC LIMIT #{limit}")
    List<CorrectionLog> selectRecent(int limit);
}