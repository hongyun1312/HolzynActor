package com.holzyn.actor.archfixture;

import org.springframework.transaction.annotation.Transactional;

/**
 * Metadata test fixture: a controller that violates two rules at once.
 *
 * It depends on the fake repository directly, which violates the controller to repository rule, and it declares
 * itself transactional, which violates the transaction placement rule.
 */
@Transactional
public class FakeController {

    private final FakeRepository repository = new FakeRepository();

    public String handle() {
        return repository.findSomething();
    }
}
