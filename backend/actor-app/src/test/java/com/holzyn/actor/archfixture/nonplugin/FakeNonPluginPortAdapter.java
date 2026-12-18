package com.holzyn.actor.archfixture.nonplugin;

import com.holzyn.actor.shared.port.platform.TestGatePort;

/**
 * Meta-test fixture: implements shared.port outside a plugin package, which violates R12.
 *
 * Only ArchGuardMetaTest uses it, to prove that "only a plugin package may implement a port" is not a fake rule that
 * stays green forever.
 */
public class FakeNonPluginPortAdapter implements TestGatePort {

    @Override
    public void requireTestEnabled() {
        // The fixture does nothing; it only needs the implements clause to reach the bytecode.
    }
}
