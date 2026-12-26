Feature: Checkout payment recovery

  Scenario Outline: Retrying a timed-out payment only settles the order once
    Given a customer with an order for two notebooks
    When the simulated payment times out
    And the payment completion is reported twice as <outcome>
    Then the order is <orderState> with payment <paymentState>
    And notebook stock is <onHand> with no units reserved
    And exactly one <event> event is recorded
    And a different customer cannot read the order

    Examples:
      | outcome  | orderState     | paymentState | onHand | event            |
      | SUCCESS  | PAID           | CAPTURED     | 23     | PAYMENT_CAPTURED |
      | REJECTED | PAYMENT_FAILED | REJECTED     | 25     | PAYMENT_REJECTED |
