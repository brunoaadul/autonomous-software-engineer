package com.ase.application;

import com.ase.domain.Account;
import com.ase.infrastructure.AccountRepository;
import com.stripe.StripeClient;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.SetupIntent;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class BillingService {

    private final AccountRepository accountRepository;
    private final AccountBillingService accountBillingService;
    private final String stripeSecretKey;
    private final String stripeWebhookSecret;
    private final String successUrl;
    private final String cancelUrl;

    public BillingService(
            AccountRepository accountRepository,
            AccountBillingService accountBillingService,
            @Value("${app.billing.stripe-secret-key:}") String stripeSecretKey,
            @Value("${app.billing.stripe-webhook-secret:}") String stripeWebhookSecret,
            @Value("${app.billing.success-url}") String successUrl,
            @Value("${app.billing.cancel-url}") String cancelUrl) {
        this.accountRepository = accountRepository;
        this.accountBillingService = accountBillingService;
        this.stripeSecretKey = stripeSecretKey;
        this.stripeWebhookSecret = stripeWebhookSecret;
        this.successUrl = successUrl;
        this.cancelUrl = cancelUrl;
    }

    public String createSetupSession(UUID accountId) throws StripeException {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account no longer exists."));
        if (account.hasSavedPaymentMethod()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A payment method is already saved.");
        }

        SessionCreateParams.Builder params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SETUP)
                .addPaymentMethodType(SessionCreateParams.PaymentMethodType.CARD)
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .setClientReferenceId(accountId.toString())
                .putMetadata("account_id", accountId.toString());

        if (account.getStripeCustomerId() == null) {
            params.setCustomerEmail(account.getEmail());
        } else {
            params.setCustomer(account.getStripeCustomerId());
        }

        Session session = stripeClient().v1().checkout().sessions().create(params.build());
        if (session.getUrl() == null || session.getUrl().isBlank()) {
            throw new IllegalStateException("Stripe did not return a Checkout URL.");
        }
        return session.getUrl();
    }

    public void handleWebhook(String payload, String signature) throws StripeException {
        if (stripeWebhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing webhook is not configured.");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, signature, stripeWebhookSecret);
        } catch (SignatureVerificationException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe webhook signature.", exception);
        }

        if (!"checkout.session.completed".equals(event.getType())) {
            return;
        }

        StripeObject stripeObject = event.getDataObjectDeserializer().getObject()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Stripe webhook payload could not be deserialized."));
        if (!(stripeObject instanceof Session session)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unexpected Stripe webhook object.");
        }
        completeSetup(session);
    }

    void completeSetup(Session session) throws StripeException {
        if (!"setup".equals(session.getMode())) {
            return;
        }
        if (session.getClientReferenceId() == null || session.getSetupIntent() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stripe setup session is incomplete.");
        }

        UUID accountId;
        try {
            accountId = UUID.fromString(session.getClientReferenceId());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid account reference in Stripe event.", exception);
        }

        SetupIntent setupIntent = stripeClient().v1().setupIntents().retrieve(session.getSetupIntent());
        if (!"succeeded".equals(setupIntent.getStatus()) || setupIntent.getPaymentMethod() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stripe payment method setup is not complete.");
        }

        accountBillingService.savePaymentMethod(
                accountId,
                session.getCustomer(),
                setupIntent.getPaymentMethod());
    }

    private StripeClient stripeClient() {
        if (stripeSecretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stripe billing is not configured.");
        }
        return new StripeClient(stripeSecretKey);
    }
}
