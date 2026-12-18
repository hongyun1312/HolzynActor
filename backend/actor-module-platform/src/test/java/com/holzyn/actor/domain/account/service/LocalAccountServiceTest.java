package com.holzyn.actor.domain.account.service;

import com.holzyn.actor.domain.account.entity.LocalAccount;
import com.holzyn.actor.domain.account.repository.LocalAccountRepository;
import com.holzyn.actor.domain.account.vo.LocalAccountVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the local account service.
 *
 * <p>Two groups matter: the columns that only their own endpoints may write (so a settings save
 * cannot silently reset them), and the first-read provisioning race, where losing the insert must
 * end in the winner's row rather than a failed request.</p>
 *
 * <p>Module: domain/account/service (test).</p>
 */
class LocalAccountServiceTest {

    private LocalAccountRepository repository;
    private LocalAccountProvisioner provisioner;
    private LocalAccountService service;

    /** Mutable account instance, standing in for the persisted row. */
    private final LocalAccount account = new LocalAccount();

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(LocalAccountRepository.class);
        provisioner = Mockito.mock(LocalAccountProvisioner.class);
        service = new LocalAccountService(repository, provisioner);
        when(repository.findByUserId(1L)).thenReturn(Optional.of(account));
        // Flag writers read through the locking entry point, so the mock returns the same entity.
        when(repository.findByUserIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(repository.save(any(LocalAccount.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void setLastProject_persistsProjectId() {
        LocalAccountVO vo = service.setLastProject(42L);
        assertNotNull(vo);
        assertEquals(42L, vo.getLastProjectId(), "lastProjectId should be written and returned");
    }

    @Test
    void setLastProject_nullClears() {
        service.setLastProject(42L);
        LocalAccountVO vo = service.setLastProject(null);
        assertNull(vo.getLastProjectId(), "null means clear (reserved semantics)");
    }

    @Test
    void genericSave_doesNotTouchLastProject() {
        // A settings save without lastProjectId keeps the stored value: the dedicated endpoint owns it.
        LocalAccountVO req = new LocalAccountVO();
        req.setNickname("测试");
        LocalAccountVO vo = service.save(req);
        assertNull(vo.getLastProjectId());
    }

    @Test
    void markGuideCompleted_persistsAndStampsTime() {
        LocalAccountVO vo = service.markGuideCompleted();
        assertEquals(1, vo.getGuideCompleted(), "completion flag should be written and returned");
        assertNotNull(vo.getGuideCompletedAt(), "completion time should be stamped for audit");
        assertTrue(service.isGuideCompleted(), "isGuideCompleted should read the same flag");
    }

    @Test
    void resetGuide_clearsFlagAndTime() {
        service.markGuideCompleted();
        LocalAccountVO vo = service.resetGuide();
        assertEquals(0, vo.getGuideCompleted(), "reset should return to unfinished so the guide can replay");
        assertNull(vo.getGuideCompletedAt(), "reset should clear the completion time");
        assertFalse(service.isGuideCompleted());
    }

    @Test
    void genericSave_doesNotOverwriteGuideCompleted() {
        // Otherwise saving the profile would resurrect the guide on the next start.
        service.markGuideCompleted();
        LocalAccountVO req = new LocalAccountVO();
        req.setGuideCompleted(0);
        req.setNickname("改个名");
        LocalAccountVO vo = service.save(req);
        assertEquals(1, vo.getGuideCompleted(), "guideCompleted is owned by its endpoint, not by a generic save");
    }

    @Test
    void markLayoutTourSeen_persistsAndResets() {
        LocalAccountVO seen = service.markLayoutTourSeen();
        assertEquals(1, seen.getLayoutTourSeen(), "tour-seen flag should be written and returned");
        LocalAccountVO reset = service.resetLayoutTourSeen();
        assertEquals(0, reset.getLayoutTourSeen(), "reset should return to unseen");
    }

    @Test
    void genericSave_doesNotOverwriteLayoutTourSeen() {
        service.markLayoutTourSeen();
        LocalAccountVO req = new LocalAccountVO();
        req.setLayoutTourSeen(0);
        req.setNickname("再改个名");
        assertEquals(1, service.save(req).getLayoutTourSeen(), "layoutTourSeen is owned by its endpoint");
    }

    @Test
    void getOrCreate_insertsWhenAbsent() {
        LocalAccount fresh = new LocalAccount();
        when(repository.findByUserId(1L)).thenReturn(Optional.empty());
        when(provisioner.insert(1L)).thenReturn(fresh);

        assertSame(fresh, service.getOrCreate(), "an absent row should be provisioned and returned");
    }

    @Test
    void getOrCreate_reReadsTheWinnerWhenTheInsertLoses() {
        // Two first reads race; the loser must serve the winner's row instead of failing with a 500.
        when(repository.findByUserId(1L)).thenReturn(Optional.empty(), Optional.of(account));
        when(provisioner.insert(1L)).thenThrow(new DataIntegrityViolationException("unique user index"));

        assertSame(account, service.getOrCreate(), "a lost insert should be recovered by re-reading");
    }

    @Test
    void getOrCreateForUpdate_reReadsTheWinnerWhenTheInsertLoses() {
        when(repository.findByUserIdForUpdate(1L)).thenReturn(Optional.empty(), Optional.of(account));
        when(provisioner.insert(1L)).thenThrow(new DataIntegrityViolationException("unique user index"));

        assertSame(account, service.getOrCreateForUpdate(), "a lost insert should be recovered under the lock");
    }
}
