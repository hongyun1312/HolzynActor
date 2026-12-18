package com.holzyn.actor.archfixture.modalpha;

import com.holzyn.actor.archfixture.modbeta.Beta;
import com.holzyn.actor.shared.util.NpcRefs;

/**
 * Meta-test fixture: the alpha artifact deliberately depends on the beta artifact, which crosses a boundary, and at
 * the same time depends on shared, which is legal.
 *
 * Only ArchGuardMetaTest uses it, to prove that the artifact-level edge check in ModuleBoundaryTest really fails on a
 * cross-artifact import. Writing a rule without a meta-test is like issuing yourself a safety certificate.
 */
public class Alpha {

    public String touch() {
        return new Beta().name() + NpcRefs.class.getSimpleName();
    }
}
