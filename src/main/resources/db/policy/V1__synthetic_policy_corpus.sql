CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

CREATE TABLE orderflow_policy.passages (
    id VARCHAR(40) PRIMARY KEY,
    title VARCHAR(100) NOT NULL,
    passage TEXT NOT NULL,
    embedding_model VARCHAR(120),
    embedding public.vector(768)
);

INSERT INTO orderflow_policy.passages(id, title, passage) VALUES
    ('payment-timeouts', 'Simulated payment timeouts',
     'In the OrderFlow demo, a payment timeout leaves payment pending. Open the order activity to check for the recorded completion. A late successful payment after an order expires is reversed automatically.'),
    ('return-eligibility', 'Return eligibility',
     'In the OrderFlow demo, a signed-in customer can request a return after delivery. An operator records receipt of the return and the demo then records the simulated refund.'),
    ('stock-and-prices', 'Product stock and current prices',
     'OrderFlow lists product prices in INR. A shopping recommendation reflects stock and price at the time it was generated. Checkout checks the current price and stock again before reserving items.'),
    ('order-tracking', 'Order tracking',
     'Signed-in customers can open their own order history and view recorded activity. A demo tracking code appears after the operator dispatches the order.');
