package com.aicm.space.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.aicm.space.domain.*;
import com.aicm.task.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CollaborationServiceTest {
    private CollaborationRepository repository;
    private CollaborationService service;
    private final Instant now = Instant.parse("2026-12-02T06:00:00Z");

    @BeforeEach void setUp(){repository=mock(CollaborationRepository.class);service=new CollaborationService(repository,new ObjectMapper(),Clock.fixed(now,ZoneOffset.UTC),mock(com.aicm.audit.AuditLog.class),mock(com.aicm.task.application.ProgressLedger.class));}

    @Test void createsSpaceAndMakesCreatorTheOnlyAdmin(){
        when(repository.findIdempotentResult("u1","CREATE_SPACE","11111111-1111-1111-1111-111111111111")).thenReturn(Optional.empty());
        when(repository.findUsername("u1")).thenReturn(Optional.of("akihi06"));
        Space result=service.createSpace("u1","11111111-1111-1111-1111-111111111111","课程项目"," 说明 ");
        assertThat(result.name()).isEqualTo("课程项目");
        ArgumentCaptor<SpaceMember> member=ArgumentCaptor.forClass(SpaceMember.class);
        verify(repository).insertMember(member.capture());
        assertThat(member.getValue().role()).isEqualTo(SpaceRole.SPACE_ADMIN);
        assertThat(member.getValue().userId()).isEqualTo("u1");
    }

    @Test void refusesManagementByOrdinaryMember(){
        Space space=space();
        when(repository.findSpace("s1")).thenReturn(Optional.of(space));
        when(repository.findActiveMember("s1","u2")).thenReturn(Optional.of(member("u2",SpaceRole.MEMBER)));
        assertThatThrownBy(()->service.updateSpace("u2","s1",0,"11111111-1111-1111-1111-111111111111","new",null,false))
                .isInstanceOf(CollaborationException.class).hasMessage("没有执行此操作的权限");
    }

    @Test void enforcesExecutorCountAndCurrentMembership(){
        stubAdmin();
        when(repository.findIdempotentResult("u1","CREATE_SHARED_TASK","11111111-1111-1111-1111-111111111111")).thenReturn(Optional.empty());
        when(repository.findActiveMembers("s1")).thenReturn(List.of(member("u1",SpaceRole.SPACE_ADMIN),member("u2",SpaceRole.MEMBER)));
        assertThatThrownBy(()->service.createSharedTask("u1","11111111-1111-1111-1111-111111111111","s1","任务",null,now.plusSeconds(3600),ExecutionMode.MULTI,List.of("u2")))
                .isInstanceOf(CollaborationException.class).hasMessage("执行人数不符合执行方式");
        assertThatThrownBy(()->service.createSharedTask("u1","11111111-1111-1111-1111-111111111111","s1","任务",null,now.plusSeconds(3600),ExecutionMode.SINGLE,List.of("missing")))
                .isInstanceOf(CollaborationException.class).hasMessage("执行人员必须是当前空间成员");
    }

    @Test void createsSharedTaskAndInitialExecutorRecordsAtomically(){
        stubAdmin();
        when(repository.findIdempotentResult("u1","CREATE_SHARED_TASK","11111111-1111-1111-1111-111111111111")).thenReturn(Optional.empty());
        when(repository.findActiveMembers("s1")).thenReturn(List.of(member("u1",SpaceRole.SPACE_ADMIN),member("u2",SpaceRole.MEMBER)));
        when(repository.findUsername(any())).thenReturn(Optional.of("user"));
        ArgumentCaptor<SharedTask> task=ArgumentCaptor.forClass(SharedTask.class);
        service.createSharedTask("u1","11111111-1111-1111-1111-111111111111","s1","任务",null,now.plusSeconds(3600),ExecutionMode.MULTI,List.of("u1","u2"));
        verify(repository).insertTask(task.capture());
        verify(repository,times(2)).insertExecutor(any());
        verify(repository).insertChange(any());
        assertThat(task.getValue().overallStatus()).isEqualTo(ExecutionStatus.NOT_STARTED);
    }

    @Test void removedMemberCannotReadSpaceEvenWhenHistoricalAssignmentsRemain(){
        when(repository.findSpace("s1")).thenReturn(Optional.of(space()));
        when(repository.findActiveMember("s1","u2")).thenReturn(Optional.empty());
        assertThatThrownBy(()->service.getSpace("u2","s1")).isInstanceOf(CollaborationException.class)
                .hasMessage("没有执行此操作的权限");
    }

    @Test void acceptingInvitationReactivatesAFormerMember(){
        SpaceInvitation invitation=new SpaceInvitation("i1","s1","空间","u1","u2","former",null,InvitationStatus.PENDING,null,now);
        when(repository.findInvitation("i1")).thenReturn(Optional.of(invitation),Optional.of(new SpaceInvitation("i1","s1","空间","u1","u2","former",null,InvitationStatus.ACCEPTED,now,now)));
        when(repository.findSpace("s1")).thenReturn(Optional.of(space()));
        when(repository.respondInvitation("i1","u2","ACCEPTED",now)).thenReturn(true);
        service.respondInvitation("u2","i1",true);
        verify(repository).activateMember(argThat(member -> member.userId().equals("u2") && member.role()==SpaceRole.MEMBER));
        verify(repository).insertSpaceChange(any());
    }

    @Test void reassignmentCanSwitchModeAndRetainProgress(){
        stubAdmin();
        SharedTask task=new SharedTask("t1","u1","s1","分工",null,null,ExecutionMode.MULTI,ExecutionStatus.IN_PROGRESS,3,now,now);
        TaskExecutor retained=new TaskExecutor("t1","u1","alice",ExecutionStatus.COMPLETED,now,now,2);
        TaskExecutor departed=new TaskExecutor("t1","u2","bob",ExecutionStatus.NOT_STARTED,null,null,0);
        when(repository.findTask("t1")).thenReturn(Optional.of(task));
        when(repository.findActiveMembers("s1")).thenReturn(List.of(member("u1",SpaceRole.SPACE_ADMIN)));
        when(repository.findExecutors("t1")).thenReturn(List.of(retained,departed),List.of(retained));
        when(repository.updateTaskAssignment("t1",3,ExecutionMode.SINGLE,ExecutionStatus.COMPLETED,now)).thenReturn(true);
        service.replaceExecutors("u1","t1",3,List.of("u1"),"已交接",ExecutionMode.SINGLE);
        verify(repository).archiveAndDeleteExecutor("t1","u2","u1",now);
        verify(repository,never()).insertExecutor(any());
        verify(repository).updateTaskAssignment("t1",3,ExecutionMode.SINGLE,ExecutionStatus.COMPLETED,now);
    }

    @Test void cannotWithdrawAnotherSpacesInvitation(){
        stubAdmin();
        SpaceInvitation invitation=new SpaceInvitation("i1","s2","另一空间","u3","u2","bob",null,InvitationStatus.PENDING,null,now);
        when(repository.findInvitation("i1")).thenReturn(Optional.of(invitation));
        assertThatThrownBy(()->service.cancelInvitation("u1","s1","i1")).isInstanceOf(CollaborationException.class);
        verify(repository,never()).respondInvitation(any(),any(),any(),any());
    }

    @Test void completedShareDependsOnWorkload() {
        var done = new TaskExecutor("t","a","one",ExecutionStatus.COMPLETED,now,now,1,null,0,false,3);
        var waiting = new TaskExecutor("t","b","two",ExecutionStatus.NOT_STARTED,null,null,0);
        assertThat(new CollaborationService.TaskDetails(null,List.of(done,waiting),"NONE").averageProgress())
                .isEqualByComparingTo("75");
    }

    @Test void averageDoesNotRoundIncompleteTasksUpOrInventLegacyProgress() {
        var done = new TaskExecutor("t","u1","one",ExecutionStatus.COMPLETED,now,now,1);
        var nearly = new TaskExecutor("t","u2","two",ExecutionStatus.IN_PROGRESS,now,null,2,99,0);
        var legacy = new TaskExecutor("t","u3","three",ExecutionStatus.IN_PROGRESS,now,null,1);
        assertThat(new CollaborationService.TaskDetails(null,List.of(done,nearly),"NONE").averageProgress())
                .isEqualByComparingTo("99.5");
        assertThat(new CollaborationService.TaskDetails(null,List.of(done,legacy),"NONE").averageProgress()).isNull();
    }

    @Test void onlyNomineeCanTakeOverAndStaleRequestsCannotChangeRoles() {
        when(repository.findSpace("s1")).thenReturn(Optional.of(
                new Space("s1","u1","空间",null,SpaceStatus.ACTIVE,1,now,now,"u1","one",null,"u2")));
        when(repository.findActiveMember("s1","u3")).thenReturn(Optional.of(member("u3",SpaceRole.MEMBER)));
        when(repository.findActiveMember("s1","u2")).thenReturn(Optional.of(member("u2",SpaceRole.MEMBER)));
        assertThatThrownBy(()->service.transfer("u3","s1",1,"ACCEPT",null)).isInstanceOf(CollaborationException.class);
        assertThatThrownBy(()->service.transfer("u2","s1",0,"ACCEPT",null)).isInstanceOf(CollaborationException.class);
        verify(repository,never()).changeRole(any(),any(),any(),any());
    }

    @Test void archivedSpacePreservesHistoryAndRejectsNewWork() {
        when(repository.findSpace("s1")).thenReturn(Optional.of(
                new Space("s1","u1","空间",null,SpaceStatus.ACTIVE,1,now,now,"u1","one",now,null)));
        when(repository.findActiveMember("s1","u1")).thenReturn(Optional.of(member("u1",SpaceRole.SPACE_ADMIN)));
        assertThat(service.getSpace("u1","s1").space().archivedAt()).isEqualTo(now);
        assertThatThrownBy(()->service.createSharedTask("u1","11111111-1111-1111-1111-111111111111",
                "s1","任务",null,null,ExecutionMode.SINGLE,List.of("u1")))
                .isInstanceOf(CollaborationException.class).hasMessageContaining("归档");
        verify(repository,never()).insertTask(any());
    }

    @Test void staleImpactAndWrongNameCannotDissolveSpace() {
        stubAdmin();
        when(repository.impact("s1")).thenReturn(new CollaborationRepository.Impact("空间",2,5,2));
        for (var impact:List.of(new CollaborationRepository.Impact("空间",2,5,3),
                new CollaborationRepository.Impact("其他",2,5,2))) {
            assertThatThrownBy(()->service.dissolveSpace("u1","s1",0,true,impact))
                    .isInstanceOf(CollaborationException.class);
        }
        verify(repository,never()).dissolveSpace(any(),anyLong(),any());
    }

    @Test void currentAdminCannotLeaveAndMembersMustConfirm(){
        stubAdmin();
        assertThatThrownBy(()->service.leaveSpace("u1","s1",true)).isInstanceOf(CollaborationException.class);
        assertThatThrownBy(()->service.leaveSpace("u2","s1",false)).isInstanceOf(CollaborationException.class);
        verify(repository,never()).endMember(any(),any(),any());
    }

    @Test void stalePersonalVersionOrNewAssignmentRequiresReload() {
        stubAdmin();
        var task = new SharedTask("t","u1","s1","任务",null,null,ExecutionMode.MULTI,
                ExecutionStatus.IN_PROGRESS,5,now,now,3,null);
        var mine = new TaskExecutor("t","u1","u1",ExecutionStatus.IN_PROGRESS,now,null,2,20,0);
        when(repository.findTask("t")).thenReturn(Optional.of(task));
        when(repository.findExecutor("t","u1")).thenReturn(Optional.of(mine));
        assertThatThrownBy(() -> service.updateOwnExecutionStatus("u1","t",4,null,60,false,1L,null,false))
                .isInstanceOf(CollaborationException.class).hasMessageContaining("其他页面更新");
        assertThatThrownBy(() -> service.updateOwnExecutionStatus("u1","t",2,null,60,false,2L,null,false))
                .isInstanceOf(CollaborationException.class).hasMessageContaining("分工已变化");
        verify(repository,never()).updateTaskStatus(anyString(),anyLong(),any(),any());
    }

    @Test void suspendedExecutorCannotReviveOldAssignmentByPostingProgress() {
        when(repository.findSpace("s1")).thenReturn(Optional.of(space()));
        when(repository.findActiveMember("s1","u2")).thenReturn(Optional.of(member("u2",SpaceRole.MEMBER)));
        when(repository.findTask("t")).thenReturn(Optional.of(new SharedTask("t","u1","s1","任务",null,null,
                ExecutionMode.SINGLE,ExecutionStatus.IN_PROGRESS,2,now,now)));
        when(repository.findExecutor("t","u2")).thenReturn(Optional.of(new TaskExecutor(
                "t","u2","u2",ExecutionStatus.IN_PROGRESS,now,null,2,70,0,true)));
        assertThatThrownBy(() -> service.updateOwnExecutionStatus("u2","t",2,null,90,false,2L,null,false))
                .isInstanceOf(CollaborationException.class).hasMessageContaining("待管理员确认");
        verify(repository,never()).updateTaskStatus(anyString(),anyLong(),any(),any());
    }

    private void stubAdmin(){when(repository.findSpace("s1")).thenReturn(Optional.of(space()));when(repository.findActiveMember("s1","u1")).thenReturn(Optional.of(member("u1",SpaceRole.SPACE_ADMIN)));}
    private Space space(){return new Space("s1","u1","空间",null,SpaceStatus.ACTIVE,0,now,now);}
    private SpaceMember member(String id,SpaceRole role){return new SpaceMember("m-"+id,"s1",id,id,role,now,null);}
}
