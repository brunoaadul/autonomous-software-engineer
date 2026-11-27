package com.ase.application;

import com.ase.domain.Account;
import com.ase.infrastructure.AccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class AccountBillingService {

    private final AccountRepository accountRepository;

    public AccountBillingService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public void savePaymentMethod(UUID accountId, String customerId, String paymentMethodId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found."));
        account.savePaymentMethod(customerId, paymentMethodId);
    }
}
