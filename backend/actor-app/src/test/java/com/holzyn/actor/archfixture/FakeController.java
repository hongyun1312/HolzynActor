package com.holzyn.actor.archfixture;

import org.springframework.transaction.annotation.Transactional;

/**
 * 元测试 fixture：同时违反两条规则的控制器——
 * <ul>
 *   <li>直连 {@link FakeRepository}（违反 R02）；</li>
 *   <li>自己标 {@code @Transactional}（违反 H04）。</li>
 * </ul>
 */
@Transactional
public class FakeController {

    private final FakeRepository repository = new FakeRepository();

    public String handle() {
        return repository.findSomething();
    }
}
