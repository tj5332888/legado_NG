package io.legado.app.data.dao

import androidx.room.*
import io.legado.app.data.entities.DictRule
import kotlinx.coroutines.flow.Flow


@Dao
interface DictRuleDao {

    @get:Query("select * from dictRules order by sortNumber")
    val all: List<DictRule>

    @get:Query("select * from dictRules where enabled = 1 order by sortNumber")
    val enabled: List<DictRule>

    @Query("select * from dictRules order by sortNumber")
    fun flowAll(): Flow<List<DictRule>>

    @Query("select * from dictRules where name = :name")
    fun getByName(name: String): DictRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(vararg dictRule: DictRule)

    @Update
    fun update(vararg dictRule: DictRule)

    @Delete
    fun delete(vararg dictRule: DictRule)

    /**
     * 字典重命名时旧主键删除与新记录插入必须原子执行（DictRule 主键是 name），
     * 避免非事务「先删后插」中途异常导致旧规则已删、新规则未入库。
     */
    @Transaction
    fun replaceAtomically(oldRule: DictRule?, newRule: DictRule) {
        if (oldRule != null) {
            delete(oldRule)
        }
        insert(newRule)
    }

}