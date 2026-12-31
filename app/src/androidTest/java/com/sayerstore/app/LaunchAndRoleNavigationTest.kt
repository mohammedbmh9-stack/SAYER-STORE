package com.sayerstore.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

/**
 * Emulator smoke coverage for cold launch and the three role-entry paths.
 * These tests deliberately do not submit real credentials or mutate production data.
 */
class LaunchAndRoleNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun coldLaunchShowsGuestCatalogAndCanOpenOwnerLogin() {
        composeRule.onNodeWithText("متجر المنتجات").assertIsDisplayed()
        composeRule.onNodeWithText("دخول الإدارة").performClick()
        composeRule.onNodeWithText("دخول مالك المتجر أو المدير").assertIsDisplayed()
        composeRule.onNodeWithText("تسجيل الدخول").assertIsDisplayed()
    }

    @Test
    fun ownerStaffAndCustomerRoleTabsAreReachable() {
        composeRule.onNodeWithText("دخول الإدارة").performClick()
        composeRule.onNodeWithText("دخول مالك المتجر أو المدير").assertIsDisplayed()

        composeRule.onNodeWithText("الموظف").performClick()
        composeRule.onNodeWithText("دخول الموظفين بحساباتهم وصلاحياتهم").assertIsDisplayed()

        composeRule.onNodeWithText("العميل").performClick()
        composeRule.onNodeWithText("دخول العميل أو إنشاء حساب عميل").assertIsDisplayed()

        composeRule.onNodeWithText("المالك / المدير").performClick()
        composeRule.onNodeWithText("دخول مالك المتجر أو المدير").assertIsDisplayed()
    }
}
