package com.zcx.mapper.notice;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.notice.TodoRecord;
import com.zcx.domain.entity.notice.TodoItem;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 责任待办持久化边界。 */
@Mapper
public interface TodoItemMapper extends BaseMapper<TodoItem> {

    List<TodoRecord> listMine(@Param("accountId") Long accountId,
                              @Param("organizerId") Long organizerId,
                              @Param("platformRole") boolean platformRole,
                              @Param("organizerAdmin") boolean organizerAdmin,
                              @Param("state") String state,
                              @Param("now") LocalDateTime now);

    TodoItem selectByRefAndAccountForUpdate(@Param("todoRef") String todoRef,
                                            @Param("accountId") Long accountId,
                                            @Param("organizerId") Long organizerId,
                                            @Param("platformRole") boolean platformRole,
                                            @Param("organizerAdmin") boolean organizerAdmin,
                                            @Param("now") LocalDateTime now);

    String selectTodoRefByRequiredEvent(@Param("assigneeAccountId") Long assigneeAccountId,
                                        @Param("todoTypeCode") String todoTypeCode,
                                        @Param("sourceEventKey") String sourceEventKey);

    com.zcx.domain.query.notice.TodoRecord selectViewByRefAndAccount(@Param("todoRef") String todoRef,
                                                                   @Param("accountId") Long accountId,
                                                                   @Param("organizerId") Long organizerId,
                                                                   @Param("platformRole") boolean platformRole,
                                                                   @Param("organizerAdmin") boolean organizerAdmin,
                                                                   @Param("now") LocalDateTime now);

    int acknowledge(@Param("id") Long id,
                    @Param("accountId") Long accountId,
                    @Param("expectedVersion") Long expectedVersion,
                    @Param("acknowledgedAt") LocalDateTime acknowledgedAt,
                    @Param("updatedAt") LocalDateTime updatedAt);

    List<TodoItem> selectLegacyPendingMerchantTodosForUpdate(@Param("now") LocalDateTime now);

    List<TodoItem> selectPendingMerchantTodosByRefsForUpdate(@Param("resourceRefs") List<String> resourceRefs);

    int markTransferred(@Param("id") Long id,
                        @Param("expectedVersion") Long expectedVersion,
                        @Param("updatedAt") LocalDateTime updatedAt);
}
