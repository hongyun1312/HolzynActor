package com.holzyn.actor.archfixture.modalpha;

import com.holzyn.actor.archfixture.modbeta.Beta;
import com.holzyn.actor.shared.util.NpcRefs;

/**
 * 元测试 fixture：alpha 构件故意依赖 beta 构件（越界），同时依赖 shared（合法）。
 *
 * <p>只被 {@code ArchGuardMetaTest} 使用，证明 {@code ModuleBoundaryTest} 的「构件级边」
 * 判定真的会在跨构件 import 上失败——只写规则不做元测试，等于给自己发了一张安全证书。
 */
public class Alpha {

    public String touch() {
        return new Beta().name() + NpcRefs.class.getSimpleName();
    }
}
