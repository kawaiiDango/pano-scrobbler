package com.arn.scrobble

import com.arn.scrobble.billing.BaseBillingRepository
import com.arn.scrobble.review.BaseReviewPrompter


interface VariantStuffInterface {
    val billingRepository: BaseBillingRepository
    val reviewPrompter: BaseReviewPrompter
    val isNonPlay: Boolean
        get() = billingRepository.isNonPlay
}