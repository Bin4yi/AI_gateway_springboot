package com.agentgate.budget.service;

import com.agentgate.budget.dao.BudgetRedisDao;
import com.agentgate.budget.dto.CreateBudgetRequest;
import com.agentgate.budget.dto.ReserveRequest;
import com.agentgate.budget.dto.ReserveResponse;
import com.agentgate.budget.entity.Reservation;
import com.agentgate.budget.exception.BudgetAlreadyExistsException;
import com.agentgate.budget.exception.BudgetExceededException;
import com.agentgate.budget.exception.BudgetNotFoundException;
import com.agentgate.budget.repository.BudgetRepository;
import com.agentgate.budget.repository.ReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetServiceImplTest {

    @Mock
    private BudgetRepository budgetRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private BudgetRedisDao budgetRedisDao;

    @InjectMocks
    private BudgetServiceImpl budgetService;

    @Test
    void reserve_enoughBudget_savesHeldRow() {
        when(budgetRedisDao.reserve("acme", 50L)).thenReturn(true);
        when(reservationRepository.save(any(Reservation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ReserveResponse response = budgetService.reserve("acme", new ReserveRequest("a-1", 50L));

        assertThat(response.status()).isEqualTo("HELD");
        verify(reservationRepository).save(any(Reservation.class));
        verify(budgetRedisDao, never()).release(anyString(), anyLong());
    }

    @Test
    void reserve_refused_throwsAndNeverSaves() {
        when(budgetRedisDao.reserve("acme", 50L)).thenReturn(false);

        assertThatThrownBy(() -> budgetService.reserve("acme", new ReserveRequest("a-1", 50L)))
                .isInstanceOf(BudgetExceededException.class);

        verify(reservationRepository, never()).save(any());
        verify(budgetRedisDao, never()).release(anyString(), anyLong());
    }

    @Test
    void reserve_databaseFails_releasesRedisHold() {
        when(budgetRedisDao.reserve("acme", 50L)).thenReturn(true);
        when(reservationRepository.save(any(Reservation.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate action_id"));

        assertThatThrownBy(() -> budgetService.reserve("acme", new ReserveRequest("a-1", 50L)))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(budgetRedisDao).release("acme", 50L);
    }

    @Test
    void create_existingTenant_throws() {
        when(budgetRepository.existsById("acme")).thenReturn(true);

        assertThatThrownBy(() -> budgetService.create(new CreateBudgetRequest("acme", 100L)))
                .isInstanceOf(BudgetAlreadyExistsException.class);

        verify(budgetRedisDao, never()).init(anyString(), anyLong(), anyLong(), anyLong());
    }

    @Test
    void get_missingEverywhere_throwsNotFound() {
        when(budgetRedisDao.read("ghost")).thenReturn(Map.of());
        when(budgetRepository.findById("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> budgetService.get("ghost"))
                .isInstanceOf(BudgetNotFoundException.class);
    }
}