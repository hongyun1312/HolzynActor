package com.holzyn.actor.archfixture;

/**
 * Metadata test fixture: a repository class that violates the rules on purpose and exists only during tests, taking no
 * part in the main source scan.
 *
 * Its only purpose is to let the metadata test prove that the rules really fail, since writing rules without a metadata
 * test amounts to issuing yourself a safety certificate.
 */
public class FakeRepository {

    public String findSomething() {
        return "fixture";
    }
}
