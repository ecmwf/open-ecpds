<div class="offcanvas offcanvas-end" tabindex="-1" id="destLimitsGuide" aria-labelledby="destLimitsGuideLabel" style="width:760px;max-width:95vw">
  <div class="offcanvas-header border-bottom py-2 px-3">
    <h6 class="offcanvas-title mb-0 fw-semibold" id="destLimitsGuideLabel">Limits &amp; Failover Guide</h6>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
  </div>
  <div class="offcanvas-body p-3 small">
    <h6>Concurrency: two independent pools</h6>
    <p><strong>Destination Max Connections</strong> caps outgoing dissemination across all dissemination Hosts.
      When acquisition is enabled, the same value separately caps Master-scheduled retrievals across all acquisition Hosts.
      A value of 5 permits up to <strong>5 retrievals plus 5 outgoing transfers</strong>, subject to other limits.
      A negative value is unlimited; zero blocks new work in both pools. Lowering a limit does not interrupt work already running.</p>
    <p><strong>Host Max Connections</strong> applies per Destination by default. Set <code>ectrans.sharedConnectionLimit="true"</code>
      in the Host's Options &rarr; Properties to share its limit across Destinations using that Host record on the same Master.
      Separate Host records and independent Masters do not share this accounting. The Destination cap and scheduler pool limits still apply.</p>
    <div class="alert alert-warning py-2">Counts represent scheduled jobs, not physical sockets. Directory listings, probes and idle connections are excluded.
      One indexed retrieval counts as one job. Mover-side on-the-fly fallback retrievals bypass the acquisition limits and live retrieval count;
      an outgoing dissemination using that fallback still occupies its dissemination slots.</div>
    <h6>Dissemination Host selection and retries</h6>
    <p>Hosts are considered in priority order, with lower numbers first. The selected Host receives new dispatches;
      transfers already running on another Host may still finish there. Each Host has its own <strong>Retry Count</strong> and
      <strong>Retry Frequency</strong>. When its retry budget is exhausted, the scheduler moves to the next Host.</p>
    <p><strong>On Host Failure</strong> controls whether delivery stays with a working fallback Host or returns to the primary.
      <strong>Reset Frequency</strong> can trigger a restart after sustained use of a backup Host. These dissemination failover rules
      do not turn acquisition Hosts into a fallback chain: eligible acquisition Hosts are processed independently.</p>
    <div class="table-responsive"><table class="table table-sm table-bordered">
      <thead><tr><th scope="col">Destination setting</th><th scope="col">Effect</th></tr></thead>
      <tbody>
        <tr><th scope="row">Retry Count / Retry Frequency</th><td>Control repeated unsuccessful cycles through the dissemination Host list. Retry Frequency is the wait before another cycle; reaching the configured retry threshold holds the Destination and requires operator intervention. This is not the Host's own retry budget.</td></tr>
        <tr><th scope="row">Max Start / Start Frequency</th><td>For an individual transfer, reaching a positive Max Start threshold resets its start counter and advances its requeue counter. Unless Max Requeue is reached, it waits for Start Frequency before retrying.</td></tr>
        <tr><th scope="row">Max Requeue</th><td>A positive threshold limits those requeue cycles. Reaching it marks that transfer failed; a manual requeue is needed to retry it. It does not hold the whole Destination.</td></tr>
        <tr><th scope="row">Max Pending / Max File Size</th><td>Admission limits for new queue requests: excessive queue counts or file sizes are rejected rather than merely throttled.</td></tr>
        <tr><th scope="row">Max Inactivity</th><td>Raises a monitoring problem after the configured period without dissemination activity; it is not a connection timeout.</td></tr>
      </tbody>
    </table></div>
    <h6>Diagnosing a queue that is not moving</h6>
    <p class="mb-0">Check Enabled and the Destination's running/held state, active Host associations, Destination and Host capacity,
      then the transfer's status, next scheduled time and history. A held Destination needs attention at Destination level;
      a delayed transfer may simply be waiting for its retry time; a failed transfer needs investigation before requeueing.
      Increasing concurrency does not clear a hold or repair a failed endpoint.</p>
  </div>
</div>
<div class="offcanvas offcanvas-end" tabindex="-1" id="destAliasesGuide" aria-labelledby="destAliasesGuideLabel" style="width:760px;max-width:95vw">
  <div class="offcanvas-header border-bottom py-2 px-3">
    <h6 class="offcanvas-title mb-0 fw-semibold" id="destAliasesGuideLabel">Alias Routing Guide</h6>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
  </div>
  <div class="offcanvas-body p-3 small">
    <h6>Direction matters</h6>
    <p>An alias link <strong>A &rarr; B</strong> routes data queued to A into B as well. The <strong>Destination Aliases</strong> card
      lists this Destination's outgoing alias links. It is not a list of upstream Destinations that send data here.
      On the Destination detail page, use <strong>Aliased From</strong>, <strong>Aliases To</strong> and the alias diagram to inspect both directions.</p>
    <h6>Fan-out and chains</h6>
    <p>An acquisition Destination can retrieve products and alias them to separate customer Destinations:
      <code>acquisition &rarr; customer_a</code> and <code>acquisition &rarr; customer_b</code>.
      Each receiving Destination has its own delivery configuration, scheduling, limits and transfer status.
      Aliases create related transfer requests for shared data; they do not imply a separate physical copy of the file for each Destination.</p>
    <p>Links can form chains such as <strong>A &rarr; B &rarr; C</strong>. Review the complete diagram, not just the immediate links,
      before changing routing. Avoid cycles and unintended paths to recipients.</p>
    <h6>Conditional routing</h6>
    <p>Conditional aliases route only matching transfers. Inspect the applicable routing conditions and the annotations in the alias diagram;
      adding an association alone does not explain which subset will match. Validate with a representative product before relying on a new route.</p>
    <div class="alert alert-warning py-2">Alias routing is not an access-control grant or a Host failover mechanism.
      Authorized Web Users and Authorized Data Policies are separate associations. Check the receiving Destination's permissions,
      active state and delivery Hosts independently.</div>
    <h6>Changing associations safely</h6>
    <p class="mb-0">Check the link direction and downstream recipients before using Add or Remove. Removing an alias association does not delete
      the receiving Destination and should not be treated as cancellation of transfers already queued. After a routing change,
      inspect new transfer requests and their history at both source and receiving Destinations.</p>
  </div>
</div>
