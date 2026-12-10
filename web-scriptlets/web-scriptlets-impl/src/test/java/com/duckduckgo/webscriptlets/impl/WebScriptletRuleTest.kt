/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.webscriptlets.impl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebScriptletRuleTest {

    @Test
    fun whenHostEqualsDomainThenRuleApplies() {
        assertTrue(rule(domains = listOf("example.com")).appliesTo("example.com"))
    }

    @Test
    fun whenHostIsSubdomainOfDomainThenRuleApplies() {
        assertTrue(rule(domains = listOf("example.com")).appliesTo("www.example.com"))
        assertTrue(rule(domains = listOf("example.com")).appliesTo("a.b.example.com"))
    }

    @Test
    fun whenHostOnlyEndsWithDomainTextThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("example.com")).appliesTo("notexample.com"))
    }

    @Test
    fun whenDomainIsSubdomainOfHostThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("www.example.com")).appliesTo("example.com"))
    }

    @Test
    fun whenDomainsContainWildcardThenRuleAppliesToAnyHost() {
        assertTrue(rule(domains = listOf("*")).appliesTo("example.com"))
        assertTrue(rule(domains = listOf("*")).appliesTo("foo.bar"))
    }

    @Test
    fun whenAnyDomainMatchesThenRuleApplies() {
        assertTrue(rule(domains = listOf("foo.com", "example.com")).appliesTo("example.com"))
    }

    @Test
    fun whenNoDomainMatchesThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("foo.com", "bar.com")).appliesTo("example.com"))
    }

    @Test
    fun whenDomainsAreEmptyThenRuleDoesNotApply() {
        assertFalse(rule(domains = emptyList()).appliesTo("example.com"))
    }

    @Test
    fun whenExcludeDomainsMatchHostThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("*"), excludeDomains = listOf("example.com")).appliesTo("example.com"))
    }

    @Test
    fun whenExcludeDomainsMatchParentOfHostThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("example.com"), excludeDomains = listOf("example.com")).appliesTo("www.example.com"))
    }

    @Test
    fun whenExcludeDomainsDoNotMatchHostThenRuleApplies() {
        assertTrue(rule(domains = listOf("*"), excludeDomains = listOf("foo.com")).appliesTo("example.com"))
    }

    @Test
    fun whenExcludeDomainsContainWildcardThenRuleDoesNotApply() {
        assertFalse(rule(domains = listOf("example.com"), excludeDomains = listOf("*")).appliesTo("example.com"))
    }

    private fun rule(domains: List<String>, excludeDomains: List<String>? = null) =
        WebScriptletRule(scriptlet = "fix", domains = domains, excludeDomains = excludeDomains)
}
