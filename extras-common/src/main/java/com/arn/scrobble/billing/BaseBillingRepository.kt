package com.arn.scrobble.billing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext


abstract class BaseBillingRepository {
    protected abstract val scope: CoroutineScope
    protected abstract val receipt: Flow<Pair<String?, String?>>
    protected val checkEveryDays = 30
    protected val productId = "pscrobbler_pro"
    abstract val formattedPrice: Flow<String?>
    protected val _licenseError = MutableSharedFlow<LicenseError>()
    val licenseError = _licenseError.asSharedFlow()
    abstract val purchaseMethods: List<PurchaseMethod>
    abstract val isNonPlay: Boolean
    val licenseState by lazy {
        receipt.map { (receipt, signature) ->
            withContext(Dispatchers.IO) {
                if (receipt == null) {
                    LicenseState.NO_LICENSE
                } else if (verifyPurchase(receipt, signature)) {
                    LicenseState.VALID
                } else {
                    LicenseState.NO_LICENSE
                }
            }
        }
            .stateIn(scope, SharingStarted.Lazily, LicenseState.UNKNOWN)
    }

    abstract fun initBillingClient()

    abstract fun startDataSourceConnections()
    abstract fun endDataSourceConnections()
    abstract suspend fun queryPurchasesAsync()
    abstract suspend fun checkAndStoreLicense(receipt: String)
    protected abstract fun verifyPurchase(data: String, signature: String?): Boolean
    abstract fun launchBillingFlow(purchaseMethod: PurchaseMethod, activity: Any?)
    abstract suspend fun githubOauthFlow()
}