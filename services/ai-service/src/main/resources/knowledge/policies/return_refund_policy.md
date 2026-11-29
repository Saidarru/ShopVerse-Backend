# ShopVerse Cancellation and Refund Policy

## 1. Eligible Order Cancellation Statuses
- Customers may cancel an order directly from their ShopVerse Orders portal only when the order is in `PENDING_PAYMENT` or `CONFIRMED` status.
- Once cancelled, any reserved inventory is immediately released back to the catalogue via our outbox service.
- For confirmed orders with captured digital payments, cancellation schedules a durable refund request through our refund outbox workflow back to the original digital payment method (Credit/Debit Card, UPI, or Net Banking).
- Refunds are processed through the payment gateway and issuing banks; completion times depend on the customer's bank clearing schedule and are not instantly settled. For orders cancelled while in `PENDING_PAYMENT`, no payment capture occurred, so no financial refund is required.

## 2. Non-Cancellable Orders and Dispatched Shipments
- Orders that have progressed to `PROCESSING`, `SHIPPED`, `DELIVERED`, or `CANCELLATION_PENDING` cannot be cancelled online.
- Orders cannot be cancelled if the shipment parcel has already been dispatched with the courier, even if marked as confirmed.
- Cash on Delivery (COD) is not currently supported on ShopVerse; all transactions are processed through secure digital payment channels.

## 3. Post-Delivery Returns and Inquiries
- Automated self-service product returns, doorstep pickups, and exchanges are currently not offered through the platform.
- If you have an inquiry regarding a delivered order or require assistance, please contact ShopVerse Support with your order number.
