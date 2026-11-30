<script>
(function () {
    document.querySelectorAll('.date-pill').forEach(function (pill) {
        var raw = pill.textContent.trim();
        var d = /^\d{8}$/.test(raw) ? new Date(raw.slice(0,4) + '-' + raw.slice(4,6) + '-' + raw.slice(6,8)) : new Date(raw);
        if (!isNaN(d.getTime())) pill.title = d.toLocaleDateString(undefined, {
            weekday: 'long', year: 'numeric', month: 'long', day: 'numeric'
        });
    });
})();
</script>
