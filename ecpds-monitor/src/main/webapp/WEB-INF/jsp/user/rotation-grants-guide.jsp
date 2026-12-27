<%@ page contentType="text/html;charset=UTF-8"%>
<div class="offcanvas offcanvas-end" tabindex="-1" id="rotationGrantsGuide"
     aria-labelledby="rotationGrantsGuideLabel" style="width:760px;max-width:95vw;">
  <div class="offcanvas-header border-bottom py-2 px-3">
    <h6 class="offcanvas-title mb-0 fw-semibold" id="rotationGrantsGuideLabel">
      <i class="bi bi-book me-2 text-info"></i>Rotation Grants Guide
    </h6>
    <button type="button" class="btn-close" data-bs-dismiss="offcanvas" aria-label="Close"></button>
  </div>
  <div class="offcanvas-body p-3" style="overflow-y:auto; font-size:0.85rem;">
    <div class="alert alert-info py-2 px-3 mb-3 small d-flex align-items-start gap-2">
      <i class="bi bi-info-circle flex-shrink-0 mt-1"></i>
      <div>A rotation grant authorizes a specific <strong>Web User</strong> to use the Host password
      rotation workflow for a specific <strong>destination</strong>. It is separate from ordinary
      destination access.</div>
    </div>

    <h6 class="fw-semibold"><i class="bi bi-list-check text-primary me-2"></i>Manage grants</h6>
    <ol class="small ps-3">
      <li>Enter or select a Web User login and choose <strong>Show grants</strong> to list that user's destinations.</li>
      <li>Enter or select a destination and choose <strong>Grant</strong> to authorize that user for it.
      The destination must have an eligible dedicated SFTP Host.</li>
      <li>Choose <strong>Grant all eligible visible destinations</strong> to grant currently eligible
      destinations the user can view. Future destinations are not granted automatically.</li>
      <li>Choose <strong>Revoke</strong> beside a destination and confirm to remove that user's grant, or
      <strong>Revoke all</strong> to remove every grant of the user at once.</li>
    </ol>
    <p class="small text-muted">Each grant applies to one user and one destination. Revoking a grant
    does not undo a password already activated or change the remote account's password.</p>
    <p class="small text-muted">A grant is permanently removed if the user loses permission to view its destination.
    Restoring that permission does not restore the grant.</p>

    <h6 class="fw-semibold"><i class="bi bi-shield-check text-primary me-2"></i>Permissions and safeguards</h6>
    <ul class="small ps-3">
      <li>A rotation grant does <strong>not</strong> make a destination visible or provide Destination Operations
      access. The user also needs the existing view and Operations permissions for that destination.</li>
      <li>The grant does not itself change or reveal a password. Rotation is performed separately from the
      destination's Host workflow and is subject to configured Host eligibility, testing and activation safeguards.</li>
      <li>Hosts shared by multiple destinations cannot be rotated. A destination with both shared and eligible
      dedicated Hosts can be granted; only the eligible dedicated Hosts can be rotated.</li>
      <li>Activation requires reauthentication and the configured rotation services; granting access does not
      enable the feature or approve a Host automatically.</li>
    </ul>
    <div class="alert alert-warning py-2 px-3 small mb-0">
      Access to this page is controlled by the dedicated <code>/do/user/rotationGrants/</code> Web Resource.
      Grant administrators can grant access to any Web User, including themselves, for destinations
      that user can view.
      Assign this resource only to trusted administrators.
    </div>
  </div>
</div>
