package com.arn.scrobble.billing

import android.app.Activity
import android.content.Context
import co.touchlab.kermit.Logger
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingFlowParams.ProductDetailsParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.days

private const val TAG = "BillingRepository"
private const val PUBLIC_KEY_BASE64 =
    "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAmdJDoSt28Ps1zqsHlMgIXqnLxDOKyT+qUl4dV8eto7RL0B58DrtiUYC0LlhaM+ilx+ClPbNYlYT9VI0u2Yk0/f0uIpy4W8Hxxv5P2/nlwyEzBPd8dvEtFi4c6YB+wA0dwokhVVSLb6S3XyCZ2ONmozwZZ8RT3B+/Zs3ZdnkZDqiYDyA9lQVReCcM/lHSXQpst8zcNo00DzXG+3ptVpa3fnNhWjm+kgqjntzAV+cT53D8Qc53sHpmqQG84pFzDhiQoNH2bCy+IDs0iP40Wdjj1mzm7N0RZ2gxFawZrUwWAhvHrgXWXOV+Vhd3upqZWAhBMeeV4K/4GAR7EOwTib1ngwIDAQAB"

class BillingRepository(
    override val scope: CoroutineScope,
    override val receipt: Flow<Pair<String?, String?>>,
    private val lastCheckTime: Flow<Long>,
    private val setLastCheckTime: suspend (Long) -> Unit,
    private val setReceipt: suspend (String?, String?) -> Unit,

    httpPost: suspend (url: String, formParameters: Map<String, String>, body: String) -> String,
    deviceIdentifier: () -> String,
    openInBrowser: (url: String) -> Unit,
    private val context: Context,
) : BaseBillingRepository() {

    private val proProductDetails = MutableStateFlow<ProductDetails?>(null)
    override val formattedPrice = proProductDetails
        .map { it?.oneTimePurchaseOfferDetails?.formattedPrice }
    override val purchaseMethods = listOf(
        PurchaseMethod(
            displayName = "Google Play",
            displayDesc = "Google Play",
            link = null
        ),
    )
    override val isNonPlay = false
    private lateinit var playStoreBillingClient: BillingClient
    private val PENDING_PURCHASE_NOTIFY_THRESHOLD = 60 * 1000L


    val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                // will handle server verification, consumables, and updating the local cache
                purchases?.let { scope.launch { processPurchases(it) } }
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                // item already owned? call queryPurchasesAsync to verify and process all such items
                runBlocking {
                    queryPurchasesAsync()
                }
            }

            else -> {
                Logger.d(tag = TAG) { billingResult.debugMessage }
            }
        }
    }

    override fun initBillingClient() {
        playStoreBillingClient = BillingClient.newBuilder(context)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
            ) // required or app will crash
            .enableAutoServiceReconnection()
            .setListener(purchasesUpdatedListener)
            .build()
    }

    override fun startDataSourceConnections() {
        playStoreBillingClient.startConnection(clientStateListener)
    }

    override fun endDataSourceConnections() {
        playStoreBillingClient.endConnection()
    }


    /**
     * BACKGROUND
     *
     * Google Play Billing refers to receipts as [Purchases][Purchase]. So when a user buys
     * something, Play Billing returns a [Purchase] object that the app then uses to release the
     * [Entitlement] to the user. Receipts are pivotal within the [BillingRepository]; but they are
     * not part of the repo’s public API, because clients don’t need to know about them. When
     * the release of entitlements occurs depends on the type of purchase. For consumable products,
     * the release may be deferred until after consumption by Google Play; for non-consumable
     * products and subscriptions, the release may be deferred until after
     * [BillingClient.acknowledgePurchase] is called. You should keep receipts in the local
     * cache for augmented security and for making some transactions easier.
     *
     * THIS METHOD
     *
     * [This method][queryPurchasesAsync] grabs all the active purchases of this user and makes them
     * available to this app instance. Whereas this method plays a central role in the billing
     * system, it should be called at key junctures, such as when user the app starts.
     *
     * Because purchase data is vital to the rest of the app, this method is called each time
     * the [BillingViewModel] successfully establishes connection with the Play [BillingClient]:
     * the call comes through [onBillingSetupFinished]. Recall also from Figure 4 that this method
     * gets called from inside [onPurchasesUpdated] in the event that a purchase is "already
     * owned," which can happen if a user buys the item around the same time
     * on a different device.
     */
    override suspend fun queryPurchasesAsync() {
        if (!playStoreBillingClient.isReady)
            return

        val queryPurchasesParams = QueryPurchasesParams
            .newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        playStoreBillingClient.queryPurchasesAsync(queryPurchasesParams) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                scope.launch {
                    processPurchases(purchases)
                }
            }
        }
    }

    private suspend fun processPurchases(purchasesResult: List<Purchase>) {
        val validPurchases = mutableListOf<Purchase>()
        purchasesResult.forEach { purchase ->
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    if (verifyPurchase(purchase.originalJson, purchase.signature)) {
                        validPurchases.add(purchase)
                    }
                }

                Purchase.PurchaseState.PENDING -> {
                    if (purchase.productsList.any { it.productId == productId }) {
                        // This doesn't go away after the slow card gets declined. So, only notify recent purchases
                        if (System.currentTimeMillis() - purchase.purchaseTime < PENDING_PURCHASE_NOTIFY_THRESHOLD)
                            _licenseError.emit(LicenseError.Pending)
                    }
                }
            }
        }

        if (validPurchases.isEmpty() || !validPurchases.any { it.productsList.any { it.productId == productId } }) {
            if (licenseState.value == LicenseState.VALID) {
                val [receipt, signature] = receipt.first()

                val clearReceipt: Boolean
                if (receipt != null && signature != null && verifyPurchase(receipt, signature)) {
                    val oldPurchase = Purchase(receipt, signature)
                    val now = System.currentTimeMillis()
                    val lastVoidedTime = lastCheckTime.first()
                    val withinRefundWindow =
                        now - oldPurchase.purchaseTime in 0..(2.days.inWholeMilliseconds)
                    val gracePeriodExpired = lastVoidedTime > 0 &&
                            now - lastVoidedTime > checkEveryDays.days.inWholeMilliseconds

                    if (withinRefundWindow || gracePeriodExpired) {
                        Logger.d(tag = TAG) { "withinRefundWindow || gracePeriodExpired" }
                        clearReceipt = true
                    } else {
                        Logger.d(tag = TAG) { "!gracePeriodExpired" }

                        clearReceipt = false
                        if (lastVoidedTime <= 0)
                            setLastCheckTime(now)
                    }
                } else {
                    clearReceipt = true
                }

                if (clearReceipt)
                    setReceipt(null, null)
            }
        } else {
            validPurchases
                .forEach { purchase ->
                    if (purchase.isAcknowledged) {
                        setLastCheckTime(-1)
                        setReceipt(purchase.originalJson, purchase.signature)
                    } else {
                        val params = AcknowledgePurchaseParams.newBuilder()
                            .setPurchaseToken(purchase.purchaseToken)
                            .build()

                        playStoreBillingClient.acknowledgePurchase(params) { billingResult ->
                            when (billingResult.responseCode) {
                                BillingClient.BillingResponseCode.OK -> {
                                    scope.launch {
                                        setLastCheckTime(-1)
                                        setReceipt(purchase.originalJson, purchase.signature)
                                    }
                                }

                                BillingClient.BillingResponseCode.ITEM_NOT_OWNED -> {
                                    if (purchase.productsList.any { it.productId == productId }) {
                                        Logger.d(tag = TAG) { "Purchase not owned: ${purchase.originalJson}" }

                                        scope.launch {
                                            setReceipt(null, null)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    override fun verifyPurchase(data: String, signature: String?): Boolean {
        return try {
            Security.verifyPurchase(
                data,
                signature ?: return false,
                PUBLIC_KEY_BASE64,
            )
        } catch (e: Exception) {
            Logger.e(tag = TAG) { "Error verifying purchase: ${e.message}" }
            false
        }
    }

    private fun validateProductDetails(productDetails: ProductDetails): ProductDetails? {
        val appName = context.applicationInfo?.loadLabel(context.packageManager).toString()

        return if (productDetails.productId == productId && appName in productDetails.title &&
            appName in productDetails.name &&
            productDetails.productId != productDetails.title && productDetails.productId != productDetails.name
        )
            productDetails
        else {
            proProductDetails.value = null
            scope.launch {
                setReceipt(null, null)
            }
            null
        }
    }


    private fun fetchProductDetails(
        productId: String,
    ) {
        val queryProductDetailsParams = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(productId)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()

        playStoreBillingClient.queryProductDetailsAsync(queryProductDetailsParams) { billingResult, productDetailsResult ->
            when (billingResult.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    proProductDetails.value = productDetailsResult.productDetailsList
                        .find { it.productId == productId }
                }

                else -> {
                    Logger.d(tag = TAG) { billingResult.debugMessage }
                }
            }
        }
    }

    /**
     * This is the function to call when user wishes to make a purchase. This function will
     * launch the Google Play Billing flow. The response to this call is returned in
     * [onPurchasesUpdated]
     */
    override fun launchBillingFlow(purchaseMethod: PurchaseMethod, activity: Any?) {
        if (purchaseMethod.link == null) {
            proProductDetails.value
                ?.let { validateProductDetails(it) }
                ?.let { productDetails ->
                    val flowParams = BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(
                            listOf(
                                ProductDetailsParams.newBuilder()
                                    .setProductDetails(productDetails)
                                    .build()
                            )
                        )
                        .build()

                    playStoreBillingClient.launchBillingFlow(activity as Activity, flowParams)
                }
        }
    }

    override suspend fun checkAndStoreLicense(receipt: String) {
    }

    override suspend fun githubOauthFlow() = throw NotImplementedError("Not available")

    // Cannot access 'BillingClientStateListener' which is a supertype of 'BillingRepository'. This may be forbidden soon. Check the module classpath for missing or conflicting dependencies.
    private val clientStateListener = object : BillingClientStateListener {
        override fun onBillingSetupFinished(billingResult: BillingResult) {
            when (billingResult.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    fetchProductDetails(productId)
                    scope.launch {
                        queryPurchasesAsync()
                    }
                }

                BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> {
                    Logger.e(tag = TAG) { "BILLING_UNAVAILABLE" }
                    //Some apps may choose to make decisions based on this knowledge.
                }

                BillingClient.BillingResponseCode.ERROR -> {
                    Logger.d(tag = TAG) { billingResult.debugMessage }
                }

                else -> {
                    //do nothing. Someone else will connect it through retry policy.
                    //May choose to send to server though
                }
            }
        }

        override fun onBillingServiceDisconnected() {
            // now handled by enableAutoServiceReconnection()
        }
    }
}

