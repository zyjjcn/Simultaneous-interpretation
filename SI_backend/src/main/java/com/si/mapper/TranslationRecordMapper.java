package com.si.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.si.entity.TranslationRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TranslationRecordMapper extends BaseMapper<TranslationRecord> {

    /**
     * 根据任务ID查询翻译记录
     */
    @Select("SELECT * FROM translation_record WHERE task_id = #{taskId} ORDER BY created_at DESC")
    List<TranslationRecord> selectByTaskId(Long taskId);

    /**
     * 查询最近 N 条翻译记录
     */
    @Select("SELECT * FROM translation_record ORDER BY created_at DESC LIMIT #{limit}")
    List<TranslationRecord> selectRecent(int limit);
}